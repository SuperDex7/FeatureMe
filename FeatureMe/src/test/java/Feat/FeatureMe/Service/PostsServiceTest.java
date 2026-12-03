package Feat.FeatureMe.Service;

import Feat.FeatureMe.Dto.PostsDTO;
import Feat.FeatureMe.Dto.UserPostsDTO;
import Feat.FeatureMe.Entity.Posts;
import Feat.FeatureMe.Entity.User;
import Feat.FeatureMe.Repository.PostsRepository;
import Feat.FeatureMe.Repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PagedModel;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("PostsService Unit Tests")
class PostsServiceTest {

    @Mock
    private PostsRepository postsRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private PostViewService postViewService;

    @Mock
    private PostCommentService postCommentService;

    @Mock
    private PostLikeService postLikeService;

    @Mock
    private S3Service s3Service;

    @Mock
    private NotificationService notificationService;

    @Mock
    private AtomicUpdates atomicUpdates;

    @Mock
    private Feat.FeatureMe.Repository.PostDownloadRepository postDownloadRepository;

    @Mock
    private SellingService sellingService;

    @InjectMocks
    private PostsService postsService;

    private Posts mockPost;
    private User mockUser;

    @BeforeEach
    void setUp() {
        // Setup mock user
        mockUser = new User();
        mockUser.setId("user123");
        mockUser.setUserName("testuser");
        mockUser.setEmail("test@example.com");
        mockUser.setRole("USER");
        mockUser.setPosts(new ArrayList<>());
        mockUser.setFeaturedOn(new ArrayList<>());
        mockUser.setNotifications(new ArrayList<>());

        // Setup mock post with author
        mockPost = new Posts();
        mockPost.setId("post123");
        mockPost.setAuthor(mockUser);
        mockPost.setTitle("Test Post");
        mockPost.setDescription("Test Description");
        mockPost.setMusic("https://s3.amazonaws.com/bucket/audio.mp3");
        mockPost.setGenre(List.of("Hip-Hop"));
        mockPost.setStatus("PUBLISHED");
        mockPost.setPrice(0.0);
        mockPost.setFreeDownload(true);
        mockPost.setTime(Instant.now());
        mockPost.setTotalViews(0);
        mockPost.setTotalComments(0);
        mockPost.setTotalDownloads(0);
        mockPost.setFeatures(new ArrayList<>());
        mockPost.setPendingFeatures(new ArrayList<>());

        // Mock dependent services to return empty lists (lenient - not all tests use them)
        lenient().when(postCommentService.getRecentComments(anyString(), anyInt())).thenReturn(List.of());
        lenient().when(postLikeService.getRecentLikes(anyString(), anyInt())).thenReturn(List.of());
        lenient().when(postViewService.getRecentViews(anyString(), anyInt())).thenReturn(List.of());
    }

    @Test
    @DisplayName("Should create post successfully")
    void testCreatePost() {
        // Arrange
        Posts inputPost = new Posts();
        inputPost.setTitle("Test Post");
        inputPost.setDescription("Test Description");
        inputPost.setMusic("https://s3.amazonaws.com/bucket/audio.mp3");
        inputPost.setGenre(List.of("Hip-Hop"));
        inputPost.setPrice(0.0);
        inputPost.setFreeDownload(true);
        inputPost.setFeatures(new ArrayList<>());

        when(userRepository.findById("user123")).thenReturn(Optional.of(mockUser));
        when(postsRepository.insert(any(Posts.class))).thenAnswer(invocation -> {
            Posts post = invocation.getArgument(0);
            if (post.getId() == null) {
                post.setId("post123");
            }
            return post;
        });

        // Act
        Posts result = postsService.createPost("user123", inputPost);

        // Assert
        assertNotNull(result);
        assertEquals("post123", result.getId());
        assertEquals("Test Post", result.getTitle());
        verify(postsRepository, times(1)).insert(any(Posts.class));
        // The post id is added to the author's list atomically, not by saving the whole user
        verify(atomicUpdates, times(1)).addToUserList(eq("testuser"), eq("posts"), anyString());
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    @DisplayName("Should throw exception when user not found")
    void testCreatePost_UserNotFound() {
        // Arrange
        when(userRepository.findById("invalid")).thenReturn(Optional.empty());

        // Act & Assert
        assertThrows(IllegalArgumentException.class, () -> {
            postsService.createPost("invalid", mockPost);
        });
        verify(postsRepository, never()).insert(any(Posts.class));
    }

    @Test
    @DisplayName("Should get post by ID successfully")
    void testGetPostById() {
        // Arrange
        when(postsRepository.findById("post123")).thenReturn(Optional.of(mockPost));

        // Act
        PostsDTO result = postsService.getPostById("post123");

        // Assert
        assertNotNull(result);
        assertEquals("post123", result.id());
        assertEquals("Test Post", result.title());
        verify(postsRepository, times(1)).findById("post123");
    }

    @Test
    @DisplayName("Should throw exception when post not found")
    void testGetPostById_NotFound() {
        // Arrange
        when(postsRepository.findById("invalid")).thenReturn(Optional.empty());

        // Act & Assert
        assertThrows(IllegalArgumentException.class, () -> {
            postsService.getPostById("invalid");
        });
        verify(postsRepository, times(1)).findById("invalid");
    }

    @Test
    @DisplayName("Should delete post successfully")
    void testDeletePost() {
        // Arrange - Post has no features, so some mocks won't be used (use lenient)
        when(postsRepository.existsById("post123")).thenReturn(true);
        when(postsRepository.findById("post123")).thenReturn(Optional.of(mockPost));
        when(userRepository.findById("user123")).thenReturn(Optional.of(mockUser));
        lenient().when(userRepository.findByUserNameIn(anyList())).thenReturn(List.of());
        doNothing().when(postCommentService).deleteCommentsForPost(anyString());
        doNothing().when(postLikeService).deleteLikesForPost(anyString());
        doNothing().when(postViewService).deleteViewsForPost(anyString());
        lenient().when(s3Service.extractKeyFromUrl(anyString())).thenReturn("test-key");
        lenient().when(s3Service.deleteFile(anyString())).thenReturn(true);
        doNothing().when(postsRepository).deleteById("post123");

        // Act
        postsService.deletePost("post123");

        // Assert
        verify(postsRepository, times(1)).existsById("post123");
        verify(postsRepository, times(1)).findById("post123");
        verify(postsRepository, times(1)).deleteById("post123");
        verify(postCommentService, times(1)).deleteCommentsForPost("post123");
        verify(postLikeService, times(1)).deleteLikesForPost("post123");
        verify(postViewService, times(1)).deleteViewsForPost("post123");
        verify(atomicUpdates).removeFromUserList("testuser", "posts", "post123");
        // Nothing about the post is left behind
        verify(postDownloadRepository).deleteByPostId("post123");
        verify(notificationService).removeAllAbout("post123");
        verify(sellingService).postDeleted(mockPost);
    }

    @Test
    @DisplayName("Should throw exception when deleting non-existent post")
    void testDeletePost_NotFound() {
        // Arrange
        when(postsRepository.existsById("invalid")).thenReturn(false);

        // Act & Assert
        assertThrows(IllegalArgumentException.class, () -> {
            postsService.deletePost("invalid");
        });
        verify(postsRepository, times(1)).existsById("invalid");
        verify(postsRepository, never()).findById(anyString());
        verify(postsRepository, never()).delete(any());
    }

    @Test
    @DisplayName("Should get all paginated posts")
    void testGetAllPagedPosts() {
        // Arrange - Mock repository to return empty page
        Page<Posts> page = Page.empty();
        when(postsRepository.findByStatusOrderByTimeDesc(eq("PUBLISHED"), any(Pageable.class)))
                .thenReturn(page);

        // Act
        PagedModel<PostsDTO> result = postsService.getAllPagedPosts(0, 6);

        // Assert
        assertNotNull(result, "Paged posts should not be null");
        assertTrue(result.getContent().isEmpty(), "Should return empty page");
        verify(postsRepository, times(1)).findByStatusOrderByTimeDesc(eq("PUBLISHED"), any(Pageable.class));
    }

    @Test
    @DisplayName("a play adds one to the post's counter atomically instead of recounting expired view records")
    void addViewIncrementsCounter() {
        when(postsRepository.findById("post123")).thenReturn(Optional.of(mockPost));

        postsService.addView("post123", "listener");

        verify(postViewService).addView("post123", "listener");
        verify(atomicUpdates).incPost("post123", "totalViews", 1);
        verify(postsRepository, never()).save(any());
        verify(postViewService, never()).getTotalViews(anyString());
    }

    @Test
    @DisplayName("the view summary never reports fewer plays than the post's counter")
    void summaryUsesCounterWhenRecordsAreMissing() {
        mockPost.setTotalViews(500);
        when(postsRepository.findById("post123")).thenReturn(Optional.of(mockPost));
        when(postViewService.getViewSummary("post123")).thenReturn(new PostViewService.PostViewSummary(3, 2, 1.5));

        PostViewService.PostViewSummary summary = postsService.getPostViewSummary("post123");

        assertEquals(500, summary.getTotalViews());
        assertEquals(2, summary.getUniqueViewers());
        assertEquals(250.0, summary.getAvgViewsPerUser());
    }

    @Test
    @DisplayName("public post responses don't include who listened")
    void postDtoHasNoListeners() {
        when(postsRepository.findById("post123")).thenReturn(Optional.of(mockPost));

        PostsDTO dto = postsService.getPostById("post123");

        assertTrue(dto.views().isEmpty());
        verify(postViewService, never()).getRecentViews(anyString(), anyInt());
    }

    @Test
    @DisplayName("a page of posts loads all its authors in one query")
    void authorsBatched() {
        User bob = new User();
        bob.setId("bob-id");
        bob.setUserName("bob");
        Posts second = new Posts();
        second.setId("post456");
        second.setAuthor(bob);
        when(userRepository.findAllById(anyIterable())).thenReturn(List.of(mockUser, bob));

        List<PostsDTO> dtos = postsService.toDTOs(List.of(mockPost, second));

        verify(userRepository, times(1)).findAllById(anyIterable());
        assertEquals("testuser", dtos.get(0).author().userName());
        assertEquals("bob", dtos.get(1).author().userName());
    }

    @Test
    @DisplayName("post responses carry the real like count, not the size of the 10-like preview")
    void totalLikesInDto() {
        mockPost.setTotalLikes(250);
        when(userRepository.findAllById(anyIterable())).thenReturn(List.of(mockUser));
        assertEquals(250, postsService.toDTOs(List.of(mockPost)).get(0).totalLikes());
    }

    @Test
    @DisplayName("liked posts come back in the order they were liked")
    void likedPostsInLikeOrder() {
        Posts older = new Posts();
        older.setId("older");
        older.setAuthor(mockUser);
        Feat.FeatureMe.Entity.PostLike recent = new Feat.FeatureMe.Entity.PostLike("post123", "testuser", Instant.now());
        Feat.FeatureMe.Entity.PostLike earlier = new Feat.FeatureMe.Entity.PostLike("older", "testuser", Instant.now().minusSeconds(60));
        when(postLikeService.getLikesByUser("testuser", 0, 12)).thenReturn(new org.springframework.data.domain.PageImpl<>(List.of(recent, earlier)));
        // the database returns them in a different order
        when(postsRepository.findAllById(anyIterable())).thenReturn(List.of(older, mockPost));
        when(userRepository.findAllById(anyIterable())).thenReturn(List.of(mockUser));

        PagedModel<PostsDTO> page = postsService.getLikedPosts("testuser", 0, 12);

        assertEquals(List.of("post123", "older"), page.getContent().stream().map(PostsDTO::id).toList());
    }

    @Test
    @DisplayName("liking updates single fields, never saving the whole post or user")
    void likeIsAtomic() {
        User liker = new User();
        liker.setUserName("liker");
        when(postsRepository.findById("post123")).thenReturn(Optional.of(mockPost));
        when(userRepository.findByUserName("liker")).thenReturn(Optional.of(liker));
        when(postLikeService.toggleLike("post123", "liker")).thenReturn(true);
        when(postLikeService.getTotalLikes("post123")).thenReturn(7L);

        postsService.addLike("post123", "liker");

        verify(atomicUpdates).setPost("post123", "totalLikes", 7);
        // Likes live only in post_likes; users don't keep a copy
        verify(atomicUpdates, never()).addToUserList(anyString(), eq("likedPosts"), anyString());
        verify(postsRepository, never()).save(any());
        verify(userRepository, never()).save(any());
    }

    private Posts splitPost(String... pending) {
        Feat.FeatureMe.Entity.SaleListing sale = new Feat.FeatureMe.Entity.SaleListing();
        sale.setSplits(new ArrayList<>(List.of(new Feat.FeatureMe.Entity.SaleSplit("a1", "artist", 40))));
        mockPost.setAuthor(mockUser);
        mockPost.setFeatures(new ArrayList<>());
        mockPost.setPendingFeatures(new ArrayList<>(List.of(pending)));
        mockPost.setSale(sale);
        User artist = new User();
        artist.setId("a1");
        artist.setUserName("artist");
        when(postsRepository.findById("post123")).thenReturn(Optional.of(mockPost));
        when(userRepository.findByUserName("artist")).thenReturn(Optional.of(artist));
        return mockPost;
    }

    @Test
    @DisplayName("accepting a feature request agrees to the share of sales; declining gives it back to the author")
    void featureRequestSettlesSplit() {
        Posts accepted = splitPost("artist");
        assertTrue(postsService.approveFeature("post123", "artist"));
        assertNotNull(accepted.getSale().getSplits().get(0).getAcceptedAt());

        Posts declined = splitPost("artist");
        assertTrue(postsService.rejectFeature("post123", "artist"));
        assertTrue(declined.getSale().getSplits().isEmpty());
    }

    @Test
    @DisplayName("can't comment on or like the post of someone you've blocked or who blocked you; unliking still works")
    void blockedInteractions() {
        BlockService blocks = mock(BlockService.class);
        postsService.setBlocks(blocks);
        mockPost.setAuthor(mockUser); // testuser
        when(postsRepository.findById("post123")).thenReturn(Optional.of(mockPost));
        when(userRepository.findByUserName("troll")).thenReturn(Optional.of(new User()));
        doThrow(new SaleException(org.springframework.http.HttpStatus.FORBIDDEN, BlockService.REFUSED))
            .when(blocks).requireNotBlocked("testuser", "troll");

        assertThrows(SaleException.class, () -> postsService.addComment("post123", "troll", "hi"));
        verify(postCommentService, never()).addComment(anyString(), anyString(), anyString());

        when(postLikeService.hasUserLiked("post123", "troll")).thenReturn(false);
        assertThrows(SaleException.class, () -> postsService.addLike("post123", "troll"));
        when(postLikeService.hasUserLiked("post123", "troll")).thenReturn(true);
        postsService.addLike("post123", "troll");
        verify(postLikeService).toggleLike("post123", "troll");
    }

    @Test
    @DisplayName("answering a feature request updates your Requests count live")
    void requestCountPushed() {
        LiveUpdates live = mock(LiveUpdates.class);
        postsService.setLiveUpdates(live);
        splitPost("artist");
        when(postsRepository.countByPendingFeatures("artist")).thenReturn(2L);
        assertTrue(postsService.approveFeature("post123", "artist"));
        verify(live).requests("artist", 2L);
    }

    @Test
    @DisplayName("a list of posts loads everyone's recent likes and comments together, not post by post")
    void listBatchesLikesAndComments() {
        Posts other = new Posts();
        other.setId("post456");
        other.setAuthor(mockUser);
        mockPost.setAuthor(mockUser);
        when(userRepository.findAllById(anyIterable())).thenReturn(List.of(mockUser));
        Feat.FeatureMe.Dto.LikesDTO like = new Feat.FeatureMe.Dto.LikesDTO("fan", "pic", Instant.EPOCH);
        when(postLikeService.recentLikes(List.of("post123", "post456"), 10)).thenReturn(java.util.Map.of("post456", List.of(like)));
        when(postCommentService.recentComments(List.of("post123", "post456"), 10)).thenReturn(java.util.Map.of());

        List<PostsDTO> dtos = postsService.toDTOs(List.of(mockPost, other));

        assertTrue(dtos.get(0).likes().isEmpty());
        assertEquals(List.of(like), dtos.get(1).likes());
        verify(postLikeService, never()).getRecentLikes(anyString(), anyInt());
        verify(postCommentService, never()).getRecentComments(anyString(), anyInt());
    }

    private Feat.FeatureMe.Entity.PostComment comment(String by) {
        Feat.FeatureMe.Entity.PostComment c = new Feat.FeatureMe.Entity.PostComment();
        c.setId("c1");
        c.setPostId("post123");
        c.setUserName(by);
        c.setComment("hi");
        return c;
    }

    @Test
    @DisplayName("a comment can be deleted by its author or the post's author, nobody else")
    void commentDeleteRights() {
        mockPost.setAuthor(mockUser); // testuser
        lenient().when(postsRepository.findById("post123")).thenReturn(Optional.of(mockPost));
        when(postCommentService.findById("c1")).thenReturn(Optional.of(comment("fan")));
        when(postCommentService.remove("c1")).thenReturn(comment("fan"));

        assertFalse(postsService.deleteCommentById("c1", "stranger"));
        verify(postCommentService, never()).remove(anyString());

        assertTrue(postsService.deleteCommentById("c1", "testuser"));
        verify(atomicUpdates).incPost("post123", "totalComments", -1);
        verify(notificationService).removeComment("testuser", "post123", "fan");

        assertTrue(postsService.deleteCommentById("c1", "fan"));
    }
}
