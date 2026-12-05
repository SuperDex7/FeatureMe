package Feat.FeatureMe.Controller;

import Feat.FeatureMe.config.AuthUtils;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import Feat.FeatureMe.Dto.LoginDTO;
import Feat.FeatureMe.Dto.NotificationsDTO;
import Feat.FeatureMe.Dto.PublicUserDTO;
import Feat.FeatureMe.Dto.UserDTO;
import Feat.FeatureMe.Dto.UserPostsDTO;
import Feat.FeatureMe.Dto.UserSearchDTO;
import Feat.FeatureMe.Entity.User;
import Feat.FeatureMe.Service.JwtService;
import Feat.FeatureMe.Service.S3Service;
import Feat.FeatureMe.Service.UserService;
import Feat.FeatureMe.Service.FileUploadService;
import Feat.FeatureMe.Service.PasswordResetService;
import Feat.FeatureMe.Service.EmailVerificationException;
import Feat.FeatureMe.Service.EmailVerificationService;
import Feat.FeatureMe.Service.NotificationService;
import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.web.PagedModel;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;

import java.time.Duration;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.RequestParam;

import com.resend.*;
import com.resend.core.exception.ResendException;
import com.resend.services.emails.model.CreateEmailOptions;
import com.resend.services.emails.model.CreateEmailResponse;
import com.fasterxml.jackson.databind.ObjectMapper;







@RestController
@RequestMapping("/api/user")
public class UserController {
    private final S3Service s3Service;
    private final UserService userService;
    private final JwtService jwtService;
    private final FileUploadService fileUploadService;
    private final PasswordResetService passwordResetService;
    private final EmailVerificationService emailVerificationService;
    private final NotificationService notificationService;
    
    @Value("${resend.api.key}")
    private Resend resend;

    public UserController(UserService userService, S3Service s3Service, JwtService jwtService, FileUploadService fileUploadService, PasswordResetService passwordResetService, EmailVerificationService emailVerificationService, NotificationService notificationService) {
        this.notificationService = notificationService;
        this.userService = userService;
        this.s3Service = s3Service;
        this.jwtService = jwtService;
        this.fileUploadService = fileUploadService;
        this.passwordResetService = passwordResetService;
        this.emailVerificationService = emailVerificationService;
    }

    // Logins made before a password change stop working (optional for hand-built tests)
    private Feat.FeatureMe.Service.SessionGate sessionGate;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setSessionGate(Feat.FeatureMe.Service.SessionGate sessionGate) {
        this.sessionGate = sessionGate;
    }

    // Before launch only admins and early-access accounts can log in, and nobody can sign up.
    // Optional, so tests that build this by hand behave as after launch.
    private Feat.FeatureMe.Service.LaunchGate launchGate;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setLaunchGate(Feat.FeatureMe.Service.LaunchGate launchGate) {
        this.launchGate = launchGate;
    }

    private static final java.util.regex.Pattern EMAIL_FORMAT = java.util.regex.Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

    /**
     * Step 1 of signup: email a 6-digit code. Only a hash of it is kept, and
     * nothing about the code is sent back to the browser.
     */
    @PostMapping("/auth/email-verification/send")
    public ResponseEntity<Map<String, String>> sendSignupCode(@RequestBody Map<String, String> request) {
        String email = request.get("email") == null ? "" : request.get("email").trim();
        if (!EMAIL_FORMAT.matcher(email).matches() || email.length() > 100) {
            return ResponseEntity.badRequest().body(Map.of("error", "Enter a valid email address."));
        }
        if (userService.existsByEmail(email)) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "An account with this email already exists."));
        }

        String code;
        try {
            code = emailVerificationService.issueCode(email);
        } catch (EmailVerificationException e) {
            return ResponseEntity.status(e.getStatus()).body(Map.of("error", e.getMessage()));
        }

        CreateEmailOptions params = CreateEmailOptions.builder()
            .from("Signup@featureme.co")
            .to(email)
            .subject("Your FeatureMe code: " + code)
            .html(signupEmailHtml(code))
            .build();
        try {
            resend.emails().send(params);
        } catch (ResendException e) {
            e.printStackTrace();
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                .body(Map.of("error", "We couldn't send the email. Check the address and try again."));
        }
        return ResponseEntity.ok(Map.of("message", "Code sent"));
    }

    /**
     * Step 2 of signup: swap the emailed code for a one-time token that
     * /auth/create requires. Five wrong tries and the code stops working.
     */
    @PostMapping("/auth/email-verification/verify")
    public ResponseEntity<Map<String, String>> verifySignupCode(@RequestBody Map<String, String> request) {
        try {
            String token = emailVerificationService.verifyCode(request.get("email"), request.get("code"));
            return ResponseEntity.ok(Map.of("verificationToken", token));
        } catch (EmailVerificationException e) {
            return ResponseEntity.status(e.getStatus()).body(Map.of("error", e.getMessage()));
        }
    }

    private static String signupEmailHtml(String code) {
        return "<div style='font-family: Arial, sans-serif; max-width: 600px; margin: 0 auto; padding: 24px;'>" +
              "<div style='text-align:center; margin-bottom: 24px;'>" +
                "<div style='font-size: 28px; font-weight: 800; color: #2d3748; margin-bottom: 4px;'>FeatureMe</div>" +
                "<div style='font-size: 14px; color: #718096;'>Create. Connect. Get Discovered.</div>" +
              "</div>" +
              "<div style='background: linear-gradient(135deg, #667eea, #764ba2); padding: 2px; border-radius: 14px;'>" +
                "<div style='background: #ffffff; border-radius: 12px; padding: 24px;'>" +
                  "<h2 style='margin: 0 0 8px 0; color: #2d3748; font-size: 20px;'>Verify Your Email</h2>" +
                  "<p style='margin: 0 0 16px 0; color: #4a5568; line-height: 1.6;'>" +
                    "Thanks for signing up! Use the verification code below to complete your account setup." +
                  "</p>" +
                  "<div style='background-color: #f7fafc; padding: 20px; text-align: center; margin: 20px 0; border-radius: 10px; border: 1px solid #edf2f7;'>" +
                    "<div style='color: #4a5568; font-size: 12px; letter-spacing: 1px; text-transform: uppercase; margin-bottom: 8px;'>Your verification code</div>" +
                    "<div style='color: #2b6cb0; font-weight: 800; font-size: 32px; letter-spacing: 4px;'>" + code + "</div>" +
                  "</div>" +
                  "<p style='margin: 0 0 8px 0; color: #4a5568;'>This code will expire in <strong>15 minutes</strong>.</p>" +
                  "<p style='margin: 0; color: #718096; font-size: 14px;'>If you didn't request this, you can safely ignore this email.</p>" +
                "</div>" +
              "</div>" +
              "<div style='text-align:center; color:#a0aec0; font-size:12px; margin-top:16px;'>" +
                "This is an automated message from FeatureMe • Please do not reply" +
              "</div>" +
            "</div>";
    }

    /**
     * Check if username is available
     */
    @GetMapping("/auth/check-username/{username}")
    public ResponseEntity<Map<String, Object>> checkUsernameAvailability(@PathVariable String username) {
        try {
            boolean isAvailable = !userService.existsByUserName(username);
            Map<String, Object> response = new HashMap<>();
            response.put("available", isAvailable);
            response.put("username", username);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            Map<String, Object> response = new HashMap<>();
            response.put("available", false);
            response.put("username", username);
            response.put("error", "Error checking username availability");
            return ResponseEntity.ok(response);
        }
    }

    /**
     * Check if email is available
     */
    @GetMapping("/auth/check-email/{email}")
    public ResponseEntity<Map<String, Object>> checkEmailAvailability(@PathVariable String email) {
        try {
            boolean isAvailable = !userService.existsByEmail(email);
            Map<String, Object> response = new HashMap<>();
            response.put("available", isAvailable);
            response.put("email", email);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            Map<String, Object> response = new HashMap<>();
            response.put("available", false);
            response.put("email", email);
            response.put("error", "Error checking email availability");
            return ResponseEntity.ok(response);
        }
    }
    

    // Default image URLs from S3
    private static final String DEFAULT_PROFILE_PIC_URL = "https://featuremellc.s3.us-east-2.amazonaws.com/defaults/dpp.jpg";
    private static final String DEFAULT_BANNER_URL = "https://featuremellc.s3.us-east-2.amazonaws.com/defaults/pb.jpg";
    
    /**
     * The web client's JWT cookie. HttpOnly so scripts can't read it, Secure so it only
     * travels over HTTPS, and SameSite=Lax so other sites can't send it with their requests.
     */
    public static ResponseCookie sessionCookie(String value, Duration maxAge) {
        return ResponseCookie.from("sessionToken", value)
            .httpOnly(true)
            .secure(true)
            .sameSite("Lax")
            .path("/")
            .maxAge(maxAge)
            .build();
    }

    /**
     * Helper method to get default profile picture URL, replacing relative paths with S3 URL
     */
    private String getDefaultProfilePicUrl(String profilePic) {
        if (profilePic == null || profilePic.isEmpty() || profilePic.equals("/dpp.jpg")) {
            return DEFAULT_PROFILE_PIC_URL;
        }
        return profilePic;
    }
    
    /**
     * Helper method to get default banner URL, replacing relative paths with S3 URL
     */
    private String getDefaultBannerUrl(String banner) {
        if (banner == null || banner.isEmpty() || banner.equals("/pb.jpg")) {
            return DEFAULT_BANNER_URL;
        }
        return banner;
    }

    /**
     * Step 3 of signup. Needs the token from /auth/email-verification/verify for
     * the same email. Only the fields a new user may choose are read from the
     * request; role, badges, posts and the like are always set here.
     */
    @PostMapping(path = "/auth/create", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> createUser(@RequestPart("user") String userJson,
    @RequestPart(value = "pp", required = false) MultipartFile pp,
    @RequestPart(value = "banner", required = false) MultipartFile banner,
    @RequestParam(value = "verificationToken", required = false) String verificationToken) throws IOException {

        ObjectMapper mapper = new ObjectMapper();
        User submitted = mapper.readValue(userJson, User.class);

        String email = submitted.getEmail() == null ? "" : submitted.getEmail().trim();
        String userName = submitted.getUserName() == null ? "" : submitted.getUserName().trim();
        String password = submitted.getPassword();
        if (email.isEmpty() || userName.length() < 3 || userName.length() > 30 || password == null || password.length() < 6) {
            return ResponseEntity.badRequest().body("Email, a username of 3 to 30 characters and a password of at least 6 characters are required");
        }

        // Checked before anything is uploaded or saved
        if (!emailVerificationService.isVerified(email, verificationToken)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body("Verify your email before creating an account");
        }

        User user = new User();
        user.setUserName(userName);
        user.setEmail(email);
        user.setEmailConfirmed(true); // they typed the code we emailed (checked just above)
        user.setPassword(password);
        user.setRole("USER");
        // Before launch this reserves the name; they're emailed when FeatureMe opens
        boolean reserved = launchGate != null && !launchGate.isOpen(java.time.Instant.now());
        if (reserved) user.setReservedAt(java.time.Instant.now());
        user.setBio(trimTo(submitted.getBio(), 50));
        user.setAbout(trimTo(submitted.getAbout(), 250));
        user.setLocation(trimTo(submitted.getLocation(), 50));
        user.setSocialMedia(new java.util.ArrayList<>());
        user.setBadges(new java.util.ArrayList<>());
        user.setDemo(new java.util.ArrayList<>());
        user.setFeaturedOn(new java.util.ArrayList<>());
        user.setPosts(new java.util.ArrayList<>());
        
        // Handle profile picture - use default if not provided
        if (pp != null && !pp.isEmpty()) {
            // Validate uploaded profile picture
            String contentType = pp.getContentType();
            if (contentType == null || !contentType.startsWith("image/")) {
                throw new IllegalArgumentException("Profile picture must be an image file");
            }
            
            if (pp.getSize() > 5 * 1024 * 1024) {
                throw new IllegalArgumentException("Profile picture size must be less than 5MB");
            }
            
            // Validate files with role-based size limits and file types
            fileUploadService.validateFileForUserByCategory(pp, user, "image");
            
            // Upload custom profile picture
            String ppName = fileUploadService.generateUniqueFilenameWithFolder(pp, "images/profiles");
            File ppTemp = File.createTempFile("pptemp", null);
            pp.transferTo(ppTemp);
            String ppPath = ppTemp.getAbsolutePath();
            String s3Url = s3Service.uploadFile(ppName, ppPath);
            user.setProfilePic(s3Url);
            // Clean up temp file
            ppTemp.delete();
        } else {
            // Use default profile picture - replace relative path with S3 URL
            user.setProfilePic(getDefaultProfilePicUrl(user.getProfilePic()));
        }
        
        // Handle banner - use default if not provided
        if (banner != null && !banner.isEmpty()) {
            // Validate uploaded banner
            String contentType = banner.getContentType();
            if (contentType == null || !contentType.startsWith("image/")) {
                throw new IllegalArgumentException("Banner must be an image file");
            }
            
            if (banner.getSize() > 5 * 1024 * 1024) {
                throw new IllegalArgumentException("Banner size must be less than 5MB");
            }
            
            // Validate files with role-based size limits and file types
            fileUploadService.validateFileForUserByCategory(banner, user, "image");
            
            // Upload custom banner
            String bannerName = fileUploadService.generateUniqueFilenameWithFolder(banner, "images/banners");
            File bannerTemp = File.createTempFile("bannerTemp", null);
            banner.transferTo(bannerTemp);
            String bannerPath = bannerTemp.getAbsolutePath();
            String s3Url2 = s3Service.uploadFile(bannerName, bannerPath);
            user.setBanner(s3Url2);
            
            // Clean up temp file
            bannerTemp.delete();
        } else {
            // Use default banner - replace relative path with S3 URL
            user.setBanner(getDefaultBannerUrl(user.getBanner()));
        }
        
        try {
            User createdUser = userService.createUser(user);
            emailVerificationService.consume(email);
            // Never send the saved entity back: it includes the password hash
            if (reserved && launchGate.reservesOnly(createdUser, java.time.Instant.now())) {
                return ResponseEntity.ok(Map.of("message", "Username reserved", "userName", createdUser.getUserName(),
                    "reserved", true, "launchAt", launchGate.launchAt().toString()));
            }
            return ResponseEntity.ok(Map.of("message", "Account created", "userName", createdUser.getUserName()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(e.getMessage());
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body("Internal server error during user creation");
        }
    }
    private static String trimTo(String value, int max) {
        if (value == null) return "";
        String trimmed = value.trim();
        return trimmed.length() > max ? trimmed.substring(0, max) : trimmed;
    }

    @PatchMapping("/update")
    public void updateUser(@RequestPart("user") String userJson,
    @RequestPart(value = "pp", required = false) MultipartFile pp,
    @RequestPart(value = "banner", required = false) MultipartFile banner ) throws IOException {

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!AuthUtils.isLoggedIn(authentication)) {
            throw new RuntimeException("User not authenticated");
        }
        
        String email = authentication.getName();
        User userr = userService.findByUsernameOrEmail(email)
            .orElseThrow(() -> new RuntimeException("User not found"));
        
        // Parse user JSON
        ObjectMapper mapper = new ObjectMapper();
        User userUpdateData = mapper.readValue(userJson, User.class);
        
        // Handle profile picture upload if provided
        if (pp != null && !pp.isEmpty()) {
            // Delete old profile picture from S3 if it exists and is an S3 URL
            String oldProfilePic = userr.getProfilePic();
            if (oldProfilePic != null && !oldProfilePic.isEmpty() && 
                !oldProfilePic.startsWith("/") && oldProfilePic.contains("amazonaws.com")) {
                try {
                    String oldS3Key = s3Service.extractKeyFromUrl(oldProfilePic);
                    if (oldS3Key != null && oldS3Key.contains("images/profiles")) {
                        s3Service.deleteFile(oldS3Key);
                    }
                } catch (Exception e) {
                    System.err.println("Failed to delete old profile picture from S3: " + oldProfilePic + " - " + e.getMessage());
                }
            }
            
            // Validate file type
            // Validate file with role-based size limits and file types
            fileUploadService.validateFileForUserByCategory(pp, userr, "image");
            
            String ppName = fileUploadService.generateUniqueFilenameWithFolder(pp, "images/profiles");
            File ppTemp = File.createTempFile("pptemp", null);
            pp.transferTo(ppTemp);
            String ppPath = ppTemp.getAbsolutePath();
            String s3Url = s3Service.uploadFile(ppName, ppPath);
            userr.setProfilePic(s3Url);
           
            // Clean up temp file
            ppTemp.delete();
        } else if (userUpdateData.getProfilePic() != null && !userUpdateData.getProfilePic().isEmpty()) {
            // If no file upload but URL provided, use the URL
            userr.setProfilePic(userUpdateData.getProfilePic());
        }
        
        // Handle banner upload if provided
        if (banner != null && !banner.isEmpty()) {
            // Delete old banner from S3 if it exists and is an S3 URL
            String oldBanner = userr.getBanner();
            if (oldBanner != null && !oldBanner.isEmpty() && 
                !oldBanner.startsWith("/") && oldBanner.contains("amazonaws.com")) {
                try {
                    String oldS3Key = s3Service.extractKeyFromUrl(oldBanner);
                    if (oldS3Key != null && oldS3Key.contains("images/banners")) {
                        s3Service.deleteFile(oldS3Key);
                    }
                } catch (Exception e) {
                    System.err.println("Failed to delete old banner from S3: " + oldBanner + " - " + e.getMessage());
                }
            }
            
            // Validate file type
            // Validate file with role-based size limits and file types
            fileUploadService.validateFileForUserByCategory(banner, userr, "image");
            
            String bannerName = fileUploadService.generateUniqueFilenameWithFolder(banner, "images/banners");
            File bannerTemp = File.createTempFile("bannerTemp", null);
            banner.transferTo(bannerTemp);
            String bannerPath = bannerTemp.getAbsolutePath();
            String s3Url2 = s3Service.uploadFile(bannerName, bannerPath);
            userr.setBanner(s3Url2);
            
            // Clean up temp file
            bannerTemp.delete();
        } else if (userUpdateData.getBanner() != null && !userUpdateData.getBanner().isEmpty()) {
            // If no file upload but URL provided, use the URL
            userr.setBanner(userUpdateData.getBanner());
        }
        userService.setPictures(userr.getId(), userr.getProfilePic(), userr.getBanner());
        userService.updateUser(userr.getId(), userUpdateData);
    }
    
    // Profile lookups return PublicUserDTO: other users' chats, notifications,
    // liked posts, purchases and comment history are private. The owner gets
    // the full UserDTO from /me.
    @GetMapping("/get")
    public List<PublicUserDTO> getAllUsers() {
        return userService.getAllUsers().stream().map(PublicUserDTO::from).toList();
    }
    @GetMapping("/get/list/{userName}")
    public PagedModel<UserPostsDTO> getUserByName(@PathVariable String userName, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
       return userService.getUserByName(userName, page, size);

    }

    @GetMapping("/get/search/{userName}")
    public PagedModel<UserSearchDTO> getUserByNameEnhanced(@PathVariable String userName, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
       return userService.getUserByNameEnhanced(userName, page, size);
    }

    @GetMapping("/get/{userName}")
    public PublicUserDTO getUserByUserName(@PathVariable String userName) {
        return PublicUserDTO.from(userService.getAUser(userName));
    }
    @GetMapping("/get/id/{id}")
    public PublicUserDTO getUserById(@PathVariable String id){
        return PublicUserDTO.from(userService.getUserById(id));
    }
    
    @DeleteMapping("/delete/{id}")
    public ResponseEntity<?> deleteUser(@PathVariable String id) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!AuthUtils.isLoggedIn(authentication)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("User not authenticated");
        }
        
        String email = authentication.getName();
        User currentUser = userService.findByUsernameOrEmail(email)
            .orElseThrow(() -> new RuntimeException("User not found"));
        
        // Verify that the user is trying to delete their own account
        if (!currentUser.getId().equals(id)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body("You can only delete your own account");
        }
        
        try {
            userService.deleteUser(id);
            return ResponseEntity.ok().body("User and all associated data deleted successfully");
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(e.getMessage());
        } catch (Exception e) {
            System.err.println("Error deleting user " + id + ": " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body("Error deleting user. Please try again.");
        }
    }
    @PostMapping("/auth/login")
    public ResponseEntity<?> login(@RequestBody LoginDTO login, HttpServletResponse response) {
        try {
            String usernameOrEmail = login.username(); // This can be either username or email
            String password = login.password();
            
            // Authenticate against database (works with username OR email)
            User user = userService.authenticateUser(usernameOrEmail, password);
            if ("BANNED".equals(user.getRole())) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN).body("This account has been banned.");
            }
            if (launchGate != null && !launchGate.canEnter(user, java.time.Instant.now())) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", launchGate.message(), "code", "NOT_LAUNCHED"));
            }
            
            // Generate JWT token with role and email claims for optimization
            String token = jwtService.generateToken(user.getEmail(), user.getRole(), user.getEmail());
            
            // Create HttpOnly cookie for the JWT token
            response.addHeader(HttpHeaders.SET_COOKIE, sessionCookie(token, Duration.ofHours(24)).toString());
                    
            Map<String, String> responseBody = new HashMap<>();
            responseBody.put("message", "Login successful");
            responseBody.put("username", user.getUserName());
            responseBody.put("email", user.getEmail());
            responseBody.put("token", token); // Include token in response for mobile clients
            
            return ResponseEntity.ok(responseBody);
        } catch (IllegalArgumentException e) {
            // Same message for unknown user and wrong password
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("Invalid username or password");
        }
        
    }

    @GetMapping("/get/notifications/{userName}")
    public ResponseEntity<?> getMyNotifications(@PathVariable String userName) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!AuthUtils.isLoggedIn(authentication)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("Not authenticated");
        }
        User currentUser = userService.findByUsernameOrEmail(authentication.getName())
            .orElse(null);
        if (currentUser == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("Not authenticated");
        }
        // Path kept for client compatibility, but you can only read your own notifications
        if (!currentUser.getUserName().equals(userName)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body("You can only view your own notifications");
        }
        List<NotificationsDTO> notifications = userService.getNoti(currentUser.getUserName());
        return ResponseEntity.ok(notifications);
    }

    private User loggedInUserOrNull() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!AuthUtils.isLoggedIn(authentication)) return null;
        return userService.findByUsernameOrEmail(authentication.getName()).orElse(null);
    }

    /**
     * Your notifications, newest first (max 50 per request). Pass before=<time
     * of the last one you have> to get the next ones; page= also works but
     * shifts if notifications are deleted in between.
     */
    @GetMapping("/notifications")
    public ResponseEntity<?> pageMyNotifications(@RequestParam(defaultValue = "0") int page,
                                                 @RequestParam(defaultValue = "20") int size,
                                                 @RequestParam(required = false) java.time.Instant before) {
        User user = loggedInUserOrNull();
        if (user == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("Not authenticated");
        }
        return ResponseEntity.ok(new PagedModel<>(before != null
            ? notificationService.olderThan(user.getUserName(), before, size)
            : notificationService.page(user.getUserName(), page, size)));
    }

    /** Deletes one of your notifications */
    @DeleteMapping("/notifications/{notificationId}")
    public ResponseEntity<?> deleteMyNotification(@PathVariable String notificationId) {
        User user = loggedInUserOrNull();
        if (user == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("Not authenticated");
        }
        if (!notificationService.delete(user.getUserName(), notificationId)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body("Notification not found");
        }
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/notifications/clear")
    public ResponseEntity<?> clearMyNotifications() {
        try {
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            if (!AuthUtils.isLoggedIn(authentication)) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("Not authenticated");
            }

            String email = authentication.getName();
            User user = userService.findByUsernameOrEmail(email)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));

            userService.clearNotifications(user);
            return ResponseEntity.ok().body("Notifications cleared");
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Failed to clear notifications");
        }
    }
    @GetMapping("/me")
    public ResponseEntity<?> getCurrentUser() {
        try {
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            if (!AuthUtils.isLoggedIn(authentication)) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("Not authenticated");
            }
            
            String email = authentication.getName();
            User user = userService.findByUsernameOrEmail(email)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));
            
            // Note: Apple subscription status is verified when users restore purchases
            // The restore purchases flow calls /payment/validate-receipt which updates the user's role
            // For automatic real-time updates, implement Apple Server-to-Server Notifications (webhooks)
            
            UserDTO userDTO = userService.getAUser(user.getUserName(), true);
            return ResponseEntity.ok(userDTO);
        } catch (Exception e) {
            System.err.println("Error retrieving current user: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Error retrieving user info");
        }
    }
    
    /**
     * Change user password
     */
    @PostMapping("/change-password")
    public ResponseEntity<Map<String, String>> changePassword(@RequestBody Map<String, String> request, HttpServletResponse response) {
        try {
            // Get the authenticated user
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            if (!AuthUtils.isLoggedIn(authentication)) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "User not authenticated"));
            }
            
            String email = authentication.getName();
            User currentUser = userService.findByUsernameOrEmail(email)
                .orElseThrow(() -> new RuntimeException("User not found: " + email));
            
            String currentPassword = request.get("currentPassword");
            String newPassword = request.get("newPassword");
            
            // Accounts made with Sign in with Apple set their first password without a current one
            boolean needsCurrent = !currentUser.isNoPassword();
            if (newPassword == null || newPassword.trim().isEmpty()
                    || (needsCurrent && (currentPassword == null || currentPassword.trim().isEmpty()))) {
                return ResponseEntity.badRequest()
                    .body(Map.of("error", needsCurrent ? "Current password and new password are required" : "Enter a new password"));
            }
            
            // Validate new password strength (basic validation)
            if (newPassword.length() < 6) {
                return ResponseEntity.badRequest()
                    .body(Map.of("error", "New password must be at least 6 characters long"));
            }
            
            boolean success = userService.changePassword(currentUser.getId(), currentPassword, newPassword);
            
            if (success) {
                // Log out every other device (someone else may have had the old password), and give
                // this one a fresh login: the website gets a new cookie, the app saves "token"
                if (sessionGate != null) sessionGate.endOlderSessions(currentUser.getId(), currentUser.getEmail());
                String token = jwtService.generateToken(currentUser.getEmail(), currentUser.getRole(), currentUser.getEmail());
                response.addHeader(HttpHeaders.SET_COOKIE, sessionCookie(token, Duration.ofHours(24)).toString());
                return ResponseEntity.ok(Map.of("message", needsCurrent ? "Password changed successfully" : "Password set",
                    "token", token));
            } else {
                return ResponseEntity.badRequest()
                    .body(Map.of("error", "Current password is incorrect"));
            }
        } catch (Exception e) {
            System.err.println("Error changing password: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Map.of("error", "Failed to change password. Please try again."));
        }
    }

    @PostMapping("/auth/logout")
    public ResponseEntity<?> logout(HttpServletResponse response) {
        // Overwrite the session cookie with an empty one that expires immediately
        // (attributes must match the login cookie for the browser to replace it)
        response.addHeader(HttpHeaders.SET_COOKIE, sessionCookie("", Duration.ZERO).toString());
        
        Map<String, String> responseBody = new HashMap<>();
        responseBody.put("message", "Logout successful");
        
        return ResponseEntity.ok(responseBody);
    }
    
    /**
     * Send password reset code to email
     */
    @PostMapping("/auth/forgot-password")
    public ResponseEntity<Map<String, String>> forgotPassword(@RequestBody Map<String, String> request) {
        try {
            String email = request.get("email");
            
            if (email == null || email.trim().isEmpty()) {
                return ResponseEntity.badRequest()
                    .body(Map.of("error", "Email address is required"));
            }
            
            // Generate reset code
            String resetCode = passwordResetService.generateResetCode(email);
            
            // Send email with reset code
            CreateEmailOptions params = CreateEmailOptions.builder()
                .from("PasswordReset@featureme.co")
                .to(email)
                .subject("FeatureMe Password Reset")
                .html("<div style='font-family: Arial, sans-serif; max-width: 600px; margin: 0 auto;'>" +
                      "<h2 style='color: #333;'>Password Reset Request</h2>" +
                      "<p>You requested to reset your password for your FeatureMe account.</p>" +
                      "<p>Your password reset code is:</p>" +
                      "<div style='background-color: #f4f4f4; padding: 20px; text-align: center; margin: 20px 0;'>" +
                      "<h1 style='color: #007bff; font-size: 32px; letter-spacing: 4px; margin: 0;'>" + resetCode + "</h1>" +
                      "</div>" +
                      "<p><strong>This code will expire in 15 minutes.</strong></p>" +
                      "<p>If you didn't request this password reset, please ignore this email.</p>" +
                      "<p>For security reasons, this code can only be used once.</p>" +
                      "<hr style='margin: 30px 0; border: none; border-top: 1px solid #eee;'>" +
                      "<p style='color: #666; font-size: 14px;'>This is an automated message from FeatureMe. Please do not reply to this email.</p>" +
                      "</div>")
                .build();
            
            try {
                CreateEmailResponse data = resend.emails().send(params);
                System.out.println("Password reset email sent: " + data.getId());
            } catch (ResendException e) {
                e.printStackTrace();
                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "Failed to send reset email. Please try again."));
            }
            
            return ResponseEntity.ok(Map.of("message", "Password reset code sent to your email"));
            
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Map.of("error", "An error occurred. Please try again."));
        }
    }
    
    /**
     * Verify password reset code
     */
    @PostMapping("/auth/verify-reset-code")
    public ResponseEntity<Map<String, String>> verifyResetCode(@RequestBody Map<String, String> request) {
        try {
            String email = request.get("email");
            String code = request.get("code");
            
            if (email == null || email.trim().isEmpty() || code == null || code.trim().isEmpty()) {
                return ResponseEntity.badRequest()
                    .body(Map.of("error", "Email and code are required"));
            }
            
            boolean isValid = passwordResetService.verifyResetCode(email, code);
            
            if (isValid) {
                return ResponseEntity.ok(Map.of("message", "Code is valid"));
            } else {
                return ResponseEntity.badRequest()
                    .body(Map.of("error", "Invalid or expired code"));
            }
            
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Map.of("error", "An error occurred. Please try again."));
        }
    }
    
    /**
     * Reset password with code
     */
    @PostMapping("/auth/reset-password")
    public ResponseEntity<Map<String, String>> resetPassword(@RequestBody Map<String, String> request) {
        try {
            String email = request.get("email");
            String code = request.get("code");
            String newPassword = request.get("newPassword");
            
            if (email == null || email.trim().isEmpty() || 
                code == null || code.trim().isEmpty() || 
                newPassword == null || newPassword.trim().isEmpty()) {
                return ResponseEntity.badRequest()
                    .body(Map.of("error", "Email, code, and new password are required"));
            }
            
            // Validate password strength
            if (newPassword.length() < 6) {
                return ResponseEntity.badRequest()
                    .body(Map.of("error", "Password must be at least 6 characters long"));
            }
            
            boolean success = passwordResetService.resetPassword(email, code, newPassword);
            
            if (success) {
                return ResponseEntity.ok(Map.of("message", "Password reset successfully"));
            } else {
                return ResponseEntity.badRequest()
                    .body(Map.of("error", "Invalid code or password reset failed"));
            }
            
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Map.of("error", "An error occurred. Please try again."));
        }
    }
    
    
}
