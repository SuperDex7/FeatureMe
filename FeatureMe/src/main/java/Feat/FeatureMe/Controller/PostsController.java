package Feat.FeatureMe.Controller;

import Feat.FeatureMe.config.AuthUtils;
import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import org.springframework.data.web.PagedModel;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import java.util.Arrays;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import Feat.FeatureMe.Dto.PostsDTO;
import Feat.FeatureMe.Dto.ViewsDTO;
import Feat.FeatureMe.Dto.CommentDTO;
import Feat.FeatureMe.Dto.LikesDTO;
import Feat.FeatureMe.Dto.PostDownloadDTO;
import Feat.FeatureMe.Entity.Posts;
import Feat.FeatureMe.Entity.User;
import Feat.FeatureMe.Service.PostsService;
import Feat.FeatureMe.Service.PostViewService;
import Feat.FeatureMe.Service.PostDownloadService;
import Feat.FeatureMe.Service.PostLikeService;
import Feat.FeatureMe.Service.S3Service;
import Feat.FeatureMe.Service.UserService;
import Feat.FeatureMe.Service.FileUploadService;
import Feat.FeatureMe.Service.SaleException;
import Feat.FeatureMe.Service.SellingService;
import com.fasterxml.jackson.databind.ObjectMapper;




@RestController
@RequestMapping("/api/posts")
public class PostsController {
    
    private final PostsService postsService;
    private final S3Service s3Service;
    private final UserService userService;
    private final PostDownloadService postDownloadService;
    private final FileUploadService fileUploadService;
    private final SellingService sellingService;
    
    public PostsController(PostsService postsService, S3Service s3Service, UserService userService, PostDownloadService postDownloadService, FileUploadService fileUploadService, SellingService sellingService) {
        this.sellingService = sellingService;
        this.postsService = postsService;
        this.s3Service = s3Service;
        this.userService = userService;
        this.postDownloadService = postDownloadService;
        this.fileUploadService = fileUploadService;
    }
    
    // Create a post with a file upload. The "post" part contains the post's JSON data,
    // while the "file" part is the uploaded song file. For a post that's for sale, the
    // "listing" part has the licence prices ({"prices": {"BASIC": 25, ...}, "preview": "FULL"|"CLIP"}),
    // "file" is the master (WAV or MP3) and "stems" is an optional ZIP.
    @PostMapping(path ="/create")
    public PostsDTO createPost(@RequestPart("post") String postJson,
                            @RequestPart("file") MultipartFile file,
                            @RequestPart(value = "listing", required = false) String listingJson,
                            @RequestPart(value = "stems", required = false) MultipartFile stems) throws IOException {
                    
        // Get the authenticated user
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!AuthUtils.isLoggedIn(authentication)) {
            throw new RuntimeException("User not authenticated");
        }

        String email = authentication.getName();
        User user = userService.findByUsernameOrEmail(email)
            .orElseThrow(() -> new RuntimeException("User not found"));

        ObjectMapper mapper = new ObjectMapper();
        Posts posts = mapper.readValue(postJson, Posts.class);
        boolean forSale = listingJson != null && !listingJson.isBlank();

        File publicAudio;
        String publicName;
        if (forSale) {
            // Checks the licences and payout setup, makes the preview and buyers' MP3 from the
            // master, and uploads the paid files privately. Selling has its own file limits.
            SellingService.ListingRequest listing;
            try {
                listing = mapper.readValue(listingJson, SellingService.ListingRequest.class);
            } catch (IOException e) {
                throw new SaleException(HttpStatus.BAD_REQUEST, "The licence details couldn't be read.");
            }
            publicAudio = sellingService.prepareListing(posts, listing, file, stems, user).preview().toFile();
            publicName = "preview.mp3";
        } else {
            fileUploadService.validateFileForUserByCategory(file, user, "audio"); // Role-based size limits and file types
            publicAudio = File.createTempFile("temp", null);
            file.transferTo(publicAudio);
            publicName = file.getOriginalFilename();
        }

        // Upload the public track to S3 with a unique filename and folder organization
        String keyName;
        try {
            keyName = fileUploadService.generateUniqueFilenameWithFolder(publicName, "audio/posts");
            posts.setMusic(s3Service.uploadFile(keyName, publicAudio.getAbsolutePath()));
        } finally {
            publicAudio.delete();
        }

        // Create the post and return the DTO
        Posts createdPost = postsService.createPost(user.getId(), posts);
        return postsService.getPostById(createdPost.getId());
    }
    
    // Create a post with async file upload to prevent thread pool exhaustion
    @PostMapping(path ="/create-async", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public CompletableFuture<PostsDTO> createPostAsync(@RequestPart("post") String postJson,
                            @RequestPart("file") MultipartFile file) throws IOException {
        // Get the authenticated user (capture for async propagation)
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!AuthUtils.isLoggedIn(authentication)) {
            throw new RuntimeException("User not authenticated");
        }
        
        String email = authentication.getName();
        User user = userService.findByUsernameOrEmail(email)
            .orElseThrow(() -> new RuntimeException("User not found"));
        
        // Validate file type and size based on user role
        validateFileTypeForUser(file, user);
        fileUploadService.validateFileForUserByCategory(file, user, "audio");
        
        // Generate unique filename and persist to a temp file to avoid loading the whole file into heap
        String keyName = fileUploadService.generateUniqueFilenameWithFolder(file, "audio/posts");
        java.io.File tempFile = java.io.File.createTempFile("post-upload-", ".tmp");
        file.transferTo(tempFile);

        // Upload file asynchronously from file path (streams from disk), then create post
        return s3Service.uploadFileAsync(keyName, tempFile.getAbsolutePath())
            .thenApply(s3Url -> {
                // Restore authentication in async thread
                SecurityContextHolder.getContext().setAuthentication(authentication);
                try {
                    ObjectMapper mapper = new ObjectMapper();
                    Posts posts = mapper.readValue(postJson, Posts.class);
                    posts.setMusic(s3Url);
                    Posts createdPost = postsService.createPost(user.getUserName(), posts);
                    return postsService.getPostById(createdPost.getId());
                } catch (Exception e) {
                    throw new RuntimeException("Failed to create post after upload: " + e.getMessage(), e);
                } finally {
                    // Cleanup and avoid leaking auth to other tasks on this thread
                    try { tempFile.delete(); } catch (Exception ignore) {}
                    SecurityContextHolder.clearContext();
                }
            })
            .exceptionally(throwable -> {
                try { tempFile.delete(); } catch (Exception ignore) {}
                throw new RuntimeException("Failed to create post: " + throwable.getMessage(), throwable);
            });
    }
    
    private static final int MAX_PAGE_SIZE = 50;

    private static int clampSize(int size) {
        return Math.max(1, Math.min(size, MAX_PAGE_SIZE));
    }

    /** The logged-in user, or null for visitors. */
    private User currentUserOrNull() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!AuthUtils.isLoggedIn(authentication)) {
            return null;
        }
        return userService.findByUsernameOrEmail(authentication.getName()).orElse(null);
    }

    /**
     * Who listened to or downloaded a post is the author's analytics, so those
     * lists are only for the author. Counts stay public.
     */
    private void requirePostAuthor(String postId) {
        User user = currentUserOrNull();
        if (user == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Log in to see analytics");
        }
        PostsDTO post = postsService.getPostById(postId);
        if (post == null || post.author() == null || !user.getUserName().equals(post.author().userName())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the post's author can see this");
        }
    }

    /**
     * Records a play. It's always credited to whoever is logged in (or
     * "unknown"); the old userName parameter is accepted but ignored, since
     * trusting it let anyone log plays under someone else's name.
     */
    @PostMapping("view/{id}")
    public void AddView(@PathVariable String id, @RequestParam(required = false) String userName) {
        User user = currentUserOrNull();
        postsService.addView(id, user == null ? "unknown" : user.getUserName());
    }

    @GetMapping("/views/{id}")
    public List<ViewsDTO> getPostViews(@PathVariable String id) {
        requirePostAuthor(id);
        return postsService.getPostViews(id);
    }

    /** Records a download, credited the same way as plays (userName is ignored). */
    @PostMapping("/download/{id}")
    public ResponseEntity<String> trackDownload(@PathVariable String id, @RequestParam(required = false) String userName) {
        User user = currentUserOrNull();
        String finalUserName = user == null ? "unknown" : user.getUserName();
        String finalUserId = user == null ? "unknown" : user.getId();

        postDownloadService.createDownload(id, finalUserId, finalUserName);
        postsService.incrementTotalDownloads(id);

        // Only notify the author about real users
        if (user != null) {
            postsService.notifyDownload(id, finalUserName);
        }

        return ResponseEntity.ok("Download tracked successfully");
    }

    @GetMapping("/downloads/{id}")
    public List<PostDownloadDTO> getPostDownloads(@PathVariable String id) {
        requirePostAuthor(id);
        return postDownloadService.getDownloadsForPost(id);
    }

    @GetMapping("/downloads/{id}/count")
    public long getPostDownloadCount(@PathVariable String id) {
        return postDownloadService.getDownloadCountForPost(id);
    }

    @GetMapping("/downloads/{id}/paginated")
    public PagedModel<PostDownloadDTO> getPostDownloadsPaginated(
            @PathVariable String id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        requirePostAuthor(id);
        return postDownloadService.getDownloadsForPostPaginated(id, Math.max(0, page), clampSize(size));
    }

    @GetMapping("/views/{id}/paginated")
    public PagedModel<ViewsDTO> getPostViewsPaginated(
            @PathVariable String id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        requirePostAuthor(id);
        return postsService.getPostViewsPaginated(id, Math.max(0, page), clampSize(size));
    }

    @GetMapping("/views/{id}/summary")
    public PostViewService.PostViewSummary getPostViewSummary(@PathVariable String id) {
        return postsService.getPostViewSummary(id);
    }

    @GetMapping("/comments/{id}/paginated")
    public PagedModel<CommentDTO> getPostCommentsPaginated(
            @PathVariable String id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return postsService.getPostCommentsPaginated(id, Math.max(0, page), clampSize(size));
    }

    @GetMapping("/likes/{id}/paginated")
    public PagedModel<LikesDTO> getPostLikesPaginated(
            @PathVariable String id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return postsService.getPostLikesPaginated(id, Math.max(0, page), clampSize(size));
    }

    @GetMapping("/likes/{id}/summary")
    public PostLikeService.PostLikeSummary getPostLikeSummary(@PathVariable String id) {
        return postsService.getPostLikeSummary(id);
    }

    @GetMapping("/likes/{id}/check/{userName}")
    public boolean hasUserLikedPost(@PathVariable String id, @PathVariable String userName) {
        return postsService.hasUserLikedPost(id, userName);
    }

    /**
     * Which of these users liked the post (likes are public). Lets the
     * analytics list mark listeners who also liked, one page at a time.
     */
    @GetMapping("/likes/{id}/liked-by")
    public List<String> whoLiked(@PathVariable String id, @RequestParam List<String> userNames) {
        return userNames.stream()
            .filter(name -> name != null && !name.isBlank())
            .distinct()
            .limit(MAX_PAGE_SIZE)
            .filter(name -> postsService.hasUserLikedPost(id, name))
            .toList();
    }
    
    
    @GetMapping("/get")
    public PagedModel<PostsDTO> getAllPosts(@RequestParam( defaultValue = "0") int page,
    @RequestParam( defaultValue = "6") int size) {

        return postsService.getAllPagedPosts(page, size);
    }

    @GetMapping("/get/search")
    public PagedModel<PostsDTO> getSearchedPosts(@RequestParam( defaultValue = "0") int page,
    @RequestParam( defaultValue = "6") int size, @RequestParam String search) {

        return postsService.getSearchedPost(page, size, search);
    }
    
    // Comprehensive search endpoint with multiple filters and sorting
    @GetMapping("/get/advanced-search")
    public PagedModel<PostsDTO> advancedSearch(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "6") int size,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String genres,
            @RequestParam(defaultValue = "time") String sortBy) {
        
        // Parse genres from comma-separated string
        List<String> genreList = null;
        if (genres != null && !genres.trim().isEmpty()) {
            genreList = Arrays.asList(genres.split(","));
        }
        
        return postsService.searchPosts(search, genreList, sortBy, page, size);
    }
    

    @GetMapping("/get/id/{id}")
    public PostsDTO getPostById(@PathVariable String id, Posts posts) {
        return postsService.getPostById(id);
    }
    
    @GetMapping("get/title/{title}")
    public List<PostsDTO> getPostsByTitle(@PathVariable String title) {
        return postsService.getPostsbyTitle(title);
    }
    
    @GetMapping("/get/likesdesc")
    public PagedModel<PostsDTO> getPostsByLikesDesc(@RequestParam( defaultValue = "0") int page,
    @RequestParam( defaultValue = "5") int size) {
        return postsService.findByLikesDesc(page,size);
    }
    
    @GetMapping("/get/likesdesc/role/{role}")
    public PagedModel<PostsDTO> getPostsByLikesDescFilteredByRole(@PathVariable String role,
    @RequestParam( defaultValue = "0") int page,
    @RequestParam( defaultValue = "5") int size) {
        return postsService.findByUserRoleOrderByLikesDesc(role, page, size);
    }
    
    @DeleteMapping("/delete/{id}")
    public void deletePost(@PathVariable String id) {
        // Get the authenticated user
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!AuthUtils.isLoggedIn(authentication)) {
            throw new RuntimeException("User not authenticated");
        }
        
        String email = authentication.getName();
        User user = userService.findByUsernameOrEmail(email)
            .orElseThrow(() -> new RuntimeException("User not found"));
        
        // Get the post to check if user is the author
        PostsDTO post = postsService.getPostById(id);
        if (post == null) {
            throw new RuntimeException("Post not found");
        }
        
        // Check if the authenticated user is the author of the post
        if (!post.author().userName().equals(user.getUserName())) {
            throw new RuntimeException("You can only delete your own posts");
        }
        
        postsService.deletePost(id);
    }
    
    @GetMapping("/get/featuredOn/{userName}")
    public List<PostsDTO> getFeaturedOn(@PathVariable String userName) {
        return postsService.getFeaturedOn(userName);
    }

    @GetMapping("/get/all/id/{ids}")
    public PagedModel<PostsDTO> getAllById(@PathVariable List<String> ids, @RequestParam( defaultValue = "0") int page,
    @RequestParam( defaultValue = "5") int size) {
        
        return postsService.getAllById(ids, page, size);
    }
    
    /*
     * Post lists for a user, newest first. The /get/all/id/{ids} endpoints put
     * every post id in the URL, which stops working at a few hundred ids
     * (URL length limits); these look the ids up on the server instead.
     */

    private static final PagedModel<PostsDTO> EMPTY_PAGE = new PagedModel<>(org.springframework.data.domain.Page.empty());

    private PagedModel<PostsDTO> postsByIds(List<String> ids, int page, int size) {
        if (ids == null || ids.isEmpty()) return EMPTY_PAGE;
        return postsService.getAllByIdSortedByTime(ids, Math.max(0, page), clampSize(size));
    }

    /** A user's own posts (what their profile shows) */
    @GetMapping("/get/by-user/{userName}")
    public PagedModel<PostsDTO> getPostsByUser(@PathVariable String userName,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "12") int size) {
        User user = userService.findByUsernameOrEmail(userName)
            .filter(u -> userName.equals(u.getUserName()))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        return postsByIds(user.getPosts(), page, size);
    }

    /** Posts a user is featured on */
    @GetMapping("/get/featuring/{userName}")
    public PagedModel<PostsDTO> getPostsFeaturing(@PathVariable String userName,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "12") int size) {
        User user = userService.findByUsernameOrEmail(userName)
            .filter(u -> userName.equals(u.getUserName()))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        return postsByIds(user.getFeaturedOn(), page, size);
    }

    /** Your liked posts (private, so only for the logged-in user) */
    @GetMapping("/liked")
    public PagedModel<PostsDTO> getMyLikedPosts(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "12") int size) {
        User user = currentUserOrNull();
        if (user == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Log in to see your liked posts");
        }
        return postsService.getLikedPosts(user.getUserName(), Math.max(0, page), clampSize(size));
    }

    @GetMapping("/get/all/id/{ids}/sorted")
    public PagedModel<PostsDTO> getAllByIdSorted(@PathVariable List<String> ids, @RequestParam( defaultValue = "0") int page,
    @RequestParam( defaultValue = "5") int size) {
        
        return postsService.getAllByIdSortedByTime(ids, page, size);
    }
    
    @GetMapping("get/all/featuredOn/{ids}")
    public PagedModel<PostsDTO> getAllFeatureOn(@PathVariable List<String> ids, @RequestParam int page,
    @RequestParam int size) {
        return postsService.getAllById(ids, page, size);
    }
    
    @GetMapping("get/all/featuredOn/{ids}/sorted")
    public PagedModel<PostsDTO> getAllFeatureOnSorted(@PathVariable List<String> ids, @RequestParam int page,
    @RequestParam int size) {
        return postsService.getAllByIdSortedByTime(ids, page, size);
    }
    @PostMapping("/add/like/{id}")
    public ResponseEntity<String> addLikes(@PathVariable String id){
        // Get the authenticated user
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!AuthUtils.isLoggedIn(authentication)) {
            throw new RuntimeException("User not authenticated");
        }
        
        String email = authentication.getName();
        User user = userService.findByUsernameOrEmail(email)
            .orElseThrow(() -> new RuntimeException("User not found"));
        
        postsService.addLike(id, user.getUserName());
        return ResponseEntity.ok("like toggled");
    }
    
    @PostMapping("/add/comment/{id}")
    public ResponseEntity<String> addComment(@PathVariable String id, @RequestBody String comment){
        // Get the authenticated user
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!AuthUtils.isLoggedIn(authentication)) {
            throw new RuntimeException("User not authenticated");
        }
        
        String email = authentication.getName();
        User user = userService.findByUsernameOrEmail(email)
            .orElseThrow(() -> new RuntimeException("User not found"));
        
        // The website and app allow 500 characters; a little slack for line endings
        if (comment == null || comment.isBlank() || comment.length() > 1000) {
            return ResponseEntity.badRequest().body("Comments must be 1 to 500 characters.");
        }
        postsService.addComment(id, user.getUserName(), comment);
        return ResponseEntity.ok("comment added");
    }
    
    @DeleteMapping("/delete/comment/{commentId}")
    public boolean deleteComment(@PathVariable String commentId){
        // Get the authenticated user
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!AuthUtils.isLoggedIn(authentication)) {
            throw new RuntimeException("User not authenticated");
        }
        
        String email = authentication.getName();
        User user = userService.findByUsernameOrEmail(email)
            .orElseThrow(() -> new RuntimeException("User not found"));
        
        return postsService.deleteCommentById(commentId, user.getUserName());
    }
    
    @PostMapping("/approve-feature/{postId}")
    public boolean approveFeature(@PathVariable String postId) {
        // Get the authenticated user
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!AuthUtils.isLoggedIn(authentication)) {
            throw new RuntimeException("User not authenticated");
        }
        
        String email = authentication.getName();
        User user = userService.findByUsernameOrEmail(email)
            .orElseThrow(() -> new RuntimeException("User not found"));
        
        return postsService.approveFeature(postId, user.getUserName());
    }
    
    @PostMapping("/reject-feature/{postId}")
    public boolean rejectFeature(@PathVariable String postId) {
        // Get the authenticated user
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!AuthUtils.isLoggedIn(authentication)) {
            throw new RuntimeException("User not authenticated");
        }
        
        String email = authentication.getName();
        User user = userService.findByUsernameOrEmail(email)
            .orElseThrow(() -> new RuntimeException("User not found"));
        
        return postsService.rejectFeature(postId, user.getUserName());
    }
    
    @GetMapping("/pending-features")
    public List<PostsDTO> getPendingFeatureRequests() {
        // Get the authenticated user
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!AuthUtils.isLoggedIn(authentication)) {
            throw new RuntimeException("User not authenticated");
        }
        
        String email = authentication.getName();
        User user = userService.findByUsernameOrEmail(email)
            .orElseThrow(() -> new RuntimeException("User not found"));
        
        return postsService.getPendingFeatureRequests(user.getUserName());
    }

    /** For the badge in the header */
    @GetMapping("/pending-features/count")
    public java.util.Map<String, Long> countPendingFeatureRequests() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!AuthUtils.isLoggedIn(authentication)) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.UNAUTHORIZED);
        }
        User user = userService.findByUsernameOrEmail(authentication.getName())
            .orElseThrow(() -> new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.UNAUTHORIZED));
        return java.util.Map.of("count", postsService.countPendingFeatureRequests(user.getUserName()));
    }
    
    /**
     * Validates file type based on user role
     * USER: only .mp3 files
     * USERPLUS: .mp3 and .wav files
     * No other file types are allowed
     */
    private void validateFileTypeForUser(MultipartFile file, User user) {
        if (file == null || file.isEmpty()) {
            throw new RuntimeException("File is required");
        }
        
        String originalFilename = file.getOriginalFilename();
        if (originalFilename == null || originalFilename.trim().isEmpty()) {
            throw new RuntimeException("Invalid file name");
        }
        
        // Get file extension
        String fileExtension = "";
        int lastDotIndex = originalFilename.lastIndexOf('.');
        if (lastDotIndex > 0) {
            fileExtension = originalFilename.substring(lastDotIndex + 1).toLowerCase();
        }
        
        // Check MIME type as additional validation
        String contentType = file.getContentType();
        
        String userRole = user.getRole();
        
        if ("USERPLUS".equals(userRole)) {
            // USERPLUS can upload .mp3 and .wav files
            if (!"mp3".equals(fileExtension) && !"wav".equals(fileExtension)) {
                throw new RuntimeException("Plus users can only upload MP3 and WAV files. Uploaded file type: " + fileExtension);
            }
            
            // Additional MIME type validation for USERPLUS
            if (contentType != null && 
                !contentType.equals("audio/mpeg") && 
                !contentType.equals("audio/mp3") && 
                !contentType.equals("audio/wav") && 
                !contentType.equals("audio/wave") &&
                !contentType.equals("audio/x-wav")) {
                throw new RuntimeException("Invalid file type. Plus users can only upload MP3 and WAV audio files.");
            }
            
        } else if ("USER".equals(userRole)) {
            // Regular USER can only upload .mp3 files
           
            if (!"mp3".equals(fileExtension)) {
                throw new RuntimeException("Free users can only upload MP3 files. Uploaded file type: " + fileExtension + ". Upgrade to Plus for WAV support!");
            }
            
            // Additional MIME type validation for USER
            if (contentType != null && 
                !contentType.equals("audio/mpeg") && 
                !contentType.equals("audio/mp3")) {
                throw new RuntimeException("Invalid file type. Free users can only upload MP3 audio files. Upgrade to Plus for more formats!");
            }
            
        } else {
            // Unknown role or no role - deny upload
            throw new RuntimeException("Invalid user role. Cannot upload files.");
        }
        
        // Additional file size validation (optional - adjust as needed)
        long maxFileSize = "USERPLUS".equals(userRole) ? 90 * 1024 * 1024 : 15 * 1024 * 1024; // 90MB for Plus, 15MB for free
        if (file.getSize() > maxFileSize) {
            long maxSizeMB = maxFileSize / (1024 * 1024);
            throw new RuntimeException("File size exceeds limit. Maximum allowed: " + maxSizeMB + "MB for " + userRole + " users.");
        }
    }

}