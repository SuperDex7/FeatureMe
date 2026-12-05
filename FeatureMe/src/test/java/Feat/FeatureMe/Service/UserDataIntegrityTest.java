package Feat.FeatureMe.Service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.password.PasswordEncoder;

import Feat.FeatureMe.Entity.User;
import Feat.FeatureMe.Entity.UserRelation;
import Feat.FeatureMe.Repository.ChatsRepository;
import Feat.FeatureMe.Repository.DemoRepository;
import Feat.FeatureMe.Repository.PostCommentRepository;
import Feat.FeatureMe.Repository.PostDownloadRepository;
import Feat.FeatureMe.Repository.PostLikeRepository;
import Feat.FeatureMe.Repository.PostViewRepository;
import Feat.FeatureMe.Repository.PostsRepository;
import Feat.FeatureMe.Repository.UserRelationRepository;
import Feat.FeatureMe.Repository.UserRepository;

@DisplayName("User data integrity")
class UserDataIntegrityTest {

    private final UserRepository userRepository = mock(UserRepository.class);
    private final AtomicUpdates atomic = mock(AtomicUpdates.class);

    private UserService userService() {
        return new UserService(userRepository, mock(UserRelationService.class), mock(PostsRepository.class),
            mock(DemoRepository.class), mock(PostLikeRepository.class), mock(PostCommentRepository.class),
            mock(PostViewRepository.class), mock(PostDownloadRepository.class), mock(UserRelationRepository.class),
            mock(ChatsRepository.class), mock(PasswordEncoder.class), mock(S3Service.class), mock(NotificationService.class),
            atomic, mock(PostsService.class), new AdminAccess("u1"));
    }

    @Test
    @DisplayName("a profile edit can't change role, email, name, password, lists or counts, and keeps Stripe ids")
    void profileUpdateIsWhitelisted() {
        User stored = new User();
        stored.setId("u1");
        stored.setUserName("alice");
        stored.setEmail("alice@example.com");
        stored.setPassword("hash");
        stored.setRole("USER");
        stored.setBio("old bio");
        stored.setStripeCustomerId("cus_123");
        stored.setSubscriptionStatus("active");
        stored.setFollowersCount(42);
        when(userRepository.findById("u1")).thenReturn(Optional.of(stored));
        when(userRepository.existsById("u1")).thenReturn(true);

        User request = new User();
        request.setRole("USERPLUS");
        request.setEmail("evil@example.com");
        request.setUserName("admin");
        request.setPassword("new");
        request.setBadges(List.of("Verified"));
        request.setBio("  new bio  ");
        request.setAbout("");
        request.setSocialMedia(List.of("https://instagram.com/alice", " "));

        userService().updateUser("u1", request);

        // Only these fields are written; everything else (role, email, counts, ids...) isn't touched
        @SuppressWarnings("unchecked")
        ArgumentCaptor<java.util.Map<String, Object>> fields = ArgumentCaptor.forClass(java.util.Map.class);
        verify(atomic).setUserFields(eq("u1"), fields.capture());
        assertThat(fields.getValue()).containsOnlyKeys("bio", "about", "socialMedia")
            .containsEntry("bio", "new bio").containsEntry("about", "")
            .containsEntry("socialMedia", List.of("https://instagram.com/alice"));
        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("following updates both counters atomically without saving whole users")
    void followIsAtomic() {
        UserRelationRepository relations = mock(UserRelationRepository.class);
        AtomicUpdates atomic = mock(AtomicUpdates.class);
        UserRelationService service = new UserRelationService(relations, userRepository, mock(NotificationService.class), atomic);
        User alice = new User();
        alice.setUserName("alice");
        User bob = new User();
        bob.setUserName("bob");
        when(userRepository.findByUserName("alice")).thenReturn(Optional.of(alice));
        when(userRepository.findByUserName("bob")).thenReturn(Optional.of(bob));
        when(relations.findByFollowerUserNameAndFollowingUserNameAndStatus("alice", "bob", UserRelation.RelationStatus.ACTIVE))
            .thenReturn(Optional.empty());

        assertThat(service.toggleFollow("alice", "bob")).isEqualTo("Followed");

        verify(atomic).incUser("bob", "followersCount", 1);
        verify(atomic).incUser("alice", "followingCount", 1);
        verify(userRepository, never()).save(any());
    }

    private UserRelationService relations(UserRelationRepository relations, AtomicUpdates atomic) {
        User alice = new User();
        alice.setUserName("alice");
        User bob = new User();
        bob.setUserName("bob");
        when(userRepository.findByUserName("alice")).thenReturn(Optional.of(alice));
        when(userRepository.findByUserName("bob")).thenReturn(Optional.of(bob));
        return new UserRelationService(relations, userRepository, mock(NotificationService.class), atomic);
    }

    @Test
    @DisplayName("two unfollows at once only take one off the counts")
    void doubleUnfollowCountsOnce() {
        UserRelationRepository relations = mock(UserRelationRepository.class);
        AtomicUpdates atomic = mock(AtomicUpdates.class);
        UserRelationService service = relations(relations, atomic);
        when(relations.findByFollowerUserNameAndFollowingUserNameAndStatus("alice", "bob", UserRelation.RelationStatus.ACTIVE))
            .thenReturn(Optional.of(new UserRelation()));
        when(relations.deleteByFollowerUserNameAndFollowingUserNameAndStatus("alice", "bob", UserRelation.RelationStatus.ACTIVE))
            .thenReturn(1L, 0L);

        service.toggleFollow("alice", "bob");
        service.toggleFollow("alice", "bob");

        verify(atomic, org.mockito.Mockito.times(1)).incUser("bob", "followersCount", -1);
        verify(atomic, org.mockito.Mockito.times(1)).incUser("alice", "followingCount", -1);
    }

    @Test
    @DisplayName("a double-tapped follow only counts once")
    void doubleFollowCountsOnce() {
        UserRelationRepository relations = mock(UserRelationRepository.class);
        AtomicUpdates atomic = mock(AtomicUpdates.class);
        UserRelationService service = relations(relations, atomic);
        when(relations.findByFollowerUserNameAndFollowingUserNameAndStatus("alice", "bob", UserRelation.RelationStatus.ACTIVE))
            .thenReturn(Optional.empty());
        when(relations.save(any())).thenThrow(new org.springframework.dao.DuplicateKeyException("dup"));

        assertThat(service.toggleFollow("alice", "bob")).isEqualTo("Followed");

        verify(atomic, never()).incUser(any(), any(), org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    @DisplayName("password changes and picture uploads write only their own fields")
    void singleFieldWrites() {
        User stored = new User();
        stored.setId("u1");
        stored.setPassword("hash");
        when(userRepository.findById("u1")).thenReturn(Optional.of(stored));
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        when(encoder.matches("old", "hash")).thenReturn(true);
        when(encoder.encode("newpass")).thenReturn("newhash");
        UserService service = new UserService(userRepository, mock(UserRelationService.class), mock(PostsRepository.class),
            mock(DemoRepository.class), mock(PostLikeRepository.class), mock(PostCommentRepository.class),
            mock(PostViewRepository.class), mock(PostDownloadRepository.class), mock(UserRelationRepository.class),
            mock(ChatsRepository.class), encoder, mock(S3Service.class), mock(NotificationService.class),
            atomic, mock(PostsService.class), new AdminAccess("u1"));

        assertThat(service.changePassword("u1", "old", "newpass")).isTrue();
        service.setPictures("u1", "pic.png", "banner.png");

        verify(atomic).setUserFields("u1", java.util.Map.of("password", "newhash"));
        verify(atomic).setUserFields("u1", java.util.Map.of("profilePic", "pic.png", "banner", "banner.png"));
        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("deleting an account deletes each post the full way")
    void accountDeletionUsesPostDeletion() {
        User stored = new User();
        stored.setId("u1");
        stored.setUserName("alice");
        stored.setPosts(new java.util.ArrayList<>(List.of("p1", "p2")));
        when(userRepository.findById("u1")).thenReturn(Optional.of(stored));
        PostsService posts = mock(PostsService.class);
        UserService service = new UserService(userRepository, mock(UserRelationService.class), mock(PostsRepository.class),
            mock(DemoRepository.class), mock(PostLikeRepository.class), mock(PostCommentRepository.class),
            mock(PostViewRepository.class), mock(PostDownloadRepository.class), mock(UserRelationRepository.class),
            mock(ChatsRepository.class), mock(PasswordEncoder.class), mock(S3Service.class), mock(NotificationService.class),
            atomic, posts, new AdminAccess("u1"));

        service.deleteUser("u1");

        verify(posts).deletePost("p1");
        verify(posts).deletePost("p2");
    }

    @Test
    @DisplayName("liked posts come from the likes themselves, newest first, and only for /user/me")
    void likedPostsFromLikes() {
        User stored = new User();
        stored.setId("u1");
        stored.setUserName("alice");
        when(userRepository.findByUserName("alice")).thenReturn(Optional.of(stored));
        PostLikeRepository likes = mock(PostLikeRepository.class);
        Feat.FeatureMe.Entity.PostLike newest = new Feat.FeatureMe.Entity.PostLike();
        newest.setPostId("p2");
        Feat.FeatureMe.Entity.PostLike older = new Feat.FeatureMe.Entity.PostLike();
        older.setPostId("p1");
        when(likes.findPostIdsLikedBy("alice")).thenReturn(List.of(newest, older, newest));
        UserService service = new UserService(userRepository, mock(UserRelationService.class), mock(PostsRepository.class),
            mock(DemoRepository.class), likes, mock(PostCommentRepository.class),
            mock(PostViewRepository.class), mock(PostDownloadRepository.class), mock(UserRelationRepository.class),
            mock(ChatsRepository.class), mock(PasswordEncoder.class), mock(S3Service.class), mock(NotificationService.class),
            atomic, mock(PostsService.class), new AdminAccess("u1"));

        assertThat(service.getAUser("alice", true).likedPosts()).containsExactly("p2", "p1");
        assertThat(service.getAUser("alice").likedPosts()).isNull();
        // u1 is in this test's ADMIN_USER_IDS: only /user/me says so
        assertThat(service.getAUser("alice", true).admin()).isTrue();
        assertThat(service.getAUser("alice").admin()).isFalse();
    }
}
