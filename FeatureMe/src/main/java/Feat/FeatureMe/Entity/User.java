package Feat.FeatureMe.Entity;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import Feat.FeatureMe.Dto.CommentedOnDTO;
import Feat.FeatureMe.Dto.NotificationsDTO;

@Document(collection = "user")
@CompoundIndexes({
    @CompoundIndex(name = "role_created_idx", def = "{'role': 1, 'createdAt': -1}"),
    @CompoundIndex(name = "username_role_idx", def = "{'userName': 1, 'role': 1}"),
    @CompoundIndex(name = "location_role_idx", def = "{'location': 1, 'role': 1}")
})
public class User implements UserDetails{

    @Id
    private String id;

    @Indexed(unique = true)
    private String userName;

    private String password;

    @Indexed(unique = true)
    private String email;
    private String role;
    
    // Stripe-related fields
    @Indexed
    private String stripeCustomerId;
    private String stripeSubscriptionId;
    @Indexed
    private String subscriptionStatus; // Stripe: active, cancel_at_period_end, canceled, ... (App Store status is appleSubscriptionStatus)
    
    // Apple IAP-related fields
    @Indexed
    private String appleOriginalTransactionId; // Unique subscription identifier (stays same across renewals)
    private String appleSubscriptionStatus; // App Store: active, cancel_at_period_end, grace_period, billing_retry, expired, refunded, revoked
    private Long appleNotificationSignedAt; // signedDate of the newest App Store notification applied (older ones are ignored)

    // Sign in with Apple (see AppleSignInService). appleId is Apple's permanent id for this person.
    private String appleId;
    private String appleRefreshToken; // only for revoking the link when the account is deleted
    private String appleClientId; // which FeatureMe sign-in it came from: the app's bundle id or the website's Services ID
    // Sign in with Google (see GoogleSignInService): Google's permanent id for this person
    private String googleId;
    // Made with Sign in with Apple or Google and no password chosen yet (the stored one is random)
    private boolean noPassword;
    // We know this email is theirs: they typed the emailed code at sign-up or in a password reset,
    // or Apple / Google confirmed it. Only then may Apple / Google sign-in join this account by email.
    // Accounts from before 2026-12 don't have it until they do one of those.
    private boolean emailConfirmed;

    // Selling (Stripe Connect Express account that receives sale payouts)
    @Indexed
    private String stripeConnectAccountId;
    private boolean sellerReady; // Stripe can send this account money (transfers capability active)

    private int followersCount = 0;
    private int followingCount = 0;

    private String bio;
    private String about;
    private String profilePic;
    private String banner;
    private String location;
    private List<String> socialMedia;
    private List<String> badges;
    private List<String> demo;
    
    @Indexed
    private List<String> featuredOn;
    @Indexed
    private List<String> posts;
    @Indexed
    private List<String> chats;
    private List<NotificationsDTO> notifications;
    private List<CommentedOnDTO> comments;
    @CreatedDate
    @Indexed
    private Instant createdAt;
    // Moderation (set by admins with single-field updates)
    private Instant timedOutUntil;
    private String timeoutReason;
    private String banReason;
    private Instant bannedAt;
    private String roleBeforeBan;
    // Signed up before launch ("reserved" their name); gets the "We're live" email once
    private Instant reservedAt;
    private Instant launchEmailSentAt;

    public User() { }
   

    public User(String id,
                String userName,
                String password,
                String email,
                String role,
                String bio,
                String about,
                String profilePic,
                String banner,
                String location,
                List<String> socialMedia,
                List<String> badges,
                List<String> demo,
                List<String> featuredOn,
                List<String> posts,
                List<String> chats,
                List<NotificationsDTO> notifications,
                List<CommentedOnDTO> comments) {
        this.id = id;
        this.userName = userName;
        this.password = password;
        this.email = email;
        this.role = role;
        this.bio = bio;
        this.about = about;
        this.profilePic = profilePic;
        this.banner = banner;
        this.location = location;
        this.socialMedia = socialMedia;
        this.badges = badges;
        this.demo = demo;
        this.featuredOn = featuredOn;   
        this.posts = posts;
        this.chats = chats;
        this.notifications = notifications;
        this.comments = comments;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }
    
    public String getUserName() {
        return userName;
    }

    public void setUserName(String userName) {
        this.userName = userName;
    }
    @Override
    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getRole() {
        return role;
    }

    public void setRole(String role) {
        this.role = role;
    }

    public String getStripeCustomerId() {
        return stripeCustomerId;
    }

    public void setStripeCustomerId(String stripeCustomerId) {
        this.stripeCustomerId = stripeCustomerId;
    }

    public String getStripeSubscriptionId() {
        return stripeSubscriptionId;
    }

    public void setStripeSubscriptionId(String stripeSubscriptionId) {
        this.stripeSubscriptionId = stripeSubscriptionId;
    }

    public String getSubscriptionStatus() {
        return subscriptionStatus;
    }

    public void setSubscriptionStatus(String subscriptionStatus) {
        this.subscriptionStatus = subscriptionStatus;
    }

    public String getAppleOriginalTransactionId() {
        return appleOriginalTransactionId;
    }

    public void setAppleOriginalTransactionId(String appleOriginalTransactionId) {
        this.appleOriginalTransactionId = appleOriginalTransactionId;
    }

    public String getAppleSubscriptionStatus() {
        return appleSubscriptionStatus;
    }

    public void setAppleSubscriptionStatus(String appleSubscriptionStatus) {
        this.appleSubscriptionStatus = appleSubscriptionStatus;
    }

    public Long getAppleNotificationSignedAt() {
        return appleNotificationSignedAt;
    }

    public void setAppleNotificationSignedAt(Long appleNotificationSignedAt) {
        this.appleNotificationSignedAt = appleNotificationSignedAt;
    }

    public int getFollowersCount() {
        return followersCount;
    }

    public void setFollowersCount(int followersCount) {
        this.followersCount = followersCount;
    }

    public int getFollowingCount() {
        return followingCount;
    }

    public void setFollowingCount(int followingCount) {
        this.followingCount = followingCount;
    }

    public String getBio() {
        return bio;
    }

    public void setBio(String bio) {
        this.bio = bio;
    }

    public String getAbout() {
        return about;
    }

    public void setAbout(String about) {
        this.about = about;
    }

    public String getProfilePic() {
        return profilePic;
    }

    public void setProfilePic(String profilePic) {
        this.profilePic = profilePic;
    }

    public String getBanner() {
        return banner;
    }

    public void setBanner(String banner) {
        this.banner = banner;
    }

    public String getLocation() {
        return location;
    }

    public void setLocation(String location) {
        this.location = location;
    }

    public List<String> getSocialMedia() {
        return socialMedia;
    }

    public void setSocialMedia(List<String> socialMedia) {
        this.socialMedia = socialMedia;
    }

    public List<String> getBadges() {
        return badges;
    }

    public void setBadges(List<String> badges) {
        this.badges = badges;
    }

    public List<String> getDemo() {
        return demo;
    }

    public void setDemo(List<String> demo) {
        this.demo = demo;
    }

    

    

    public List<String> getFeaturedOn() {
        return featuredOn;
    }

    public void setFeaturedOn(List<String> featuredOn) {
        this.featuredOn = featuredOn;
    }


    public List<String> getPosts() {
        return posts;
    }

    public void setPosts(List<String> posts) {
        this.posts = posts;
    }

    

    public User user() {
        return this;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getReservedAt() {
        return reservedAt;
    }

    public void setReservedAt(Instant reservedAt) {
        this.reservedAt = reservedAt;
    }

    public Instant getLaunchEmailSentAt() {
        return launchEmailSentAt;
    }

    public void setLaunchEmailSentAt(Instant launchEmailSentAt) {
        this.launchEmailSentAt = launchEmailSentAt;
    }

    public List<CommentedOnDTO> getComments() {
        return comments;
    }

    public void setComments(List<CommentedOnDTO> comments) {
        this.comments = comments;
    }

    public List<String> getChats() {
        return chats;
    }

    public void setChats(List<String> chats) {
        this.chats = chats;
    }

    public List<NotificationsDTO> getNotifications() {
        return notifications;
    }

    public void setNotifications(List<NotificationsDTO> notifications) {
        this.notifications = notifications;
    }


    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority(role));
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return true;
    }

    @Override
    public String getUsername() {
        return email;
    }

    public String getStripeConnectAccountId() {
        return stripeConnectAccountId;
    }

    public void setStripeConnectAccountId(String stripeConnectAccountId) {
        this.stripeConnectAccountId = stripeConnectAccountId;
    }

    public boolean isSellerReady() {
        return sellerReady;
    }

    public void setSellerReady(boolean sellerReady) {
        this.sellerReady = sellerReady;
    }

    public Instant getTimedOutUntil() { return timedOutUntil; }
    public void setTimedOutUntil(Instant timedOutUntil) { this.timedOutUntil = timedOutUntil; }
    public String getTimeoutReason() { return timeoutReason; }
    public void setTimeoutReason(String timeoutReason) { this.timeoutReason = timeoutReason; }
    public String getBanReason() { return banReason; }
    public void setBanReason(String banReason) { this.banReason = banReason; }
    public Instant getBannedAt() { return bannedAt; }
    public void setBannedAt(Instant bannedAt) { this.bannedAt = bannedAt; }
    public String getRoleBeforeBan() { return roleBeforeBan; }
    public void setRoleBeforeBan(String roleBeforeBan) { this.roleBeforeBan = roleBeforeBan; }

    public String getAppleId() { return appleId; }
    public void setAppleId(String appleId) { this.appleId = appleId; }
    public String getAppleRefreshToken() { return appleRefreshToken; }
    public void setAppleRefreshToken(String appleRefreshToken) { this.appleRefreshToken = appleRefreshToken; }
    public String getAppleClientId() { return appleClientId; }
    public void setAppleClientId(String appleClientId) { this.appleClientId = appleClientId; }
    public boolean isNoPassword() { return noPassword; }
    public void setNoPassword(boolean noPassword) { this.noPassword = noPassword; }
    public boolean isEmailConfirmed() { return emailConfirmed; }
    public void setEmailConfirmed(boolean emailConfirmed) { this.emailConfirmed = emailConfirmed; }
    public String getGoogleId() { return googleId; }
    public void setGoogleId(String googleId) { this.googleId = googleId; }
}
