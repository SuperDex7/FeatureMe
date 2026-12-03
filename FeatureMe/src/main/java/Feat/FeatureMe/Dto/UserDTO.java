package Feat.FeatureMe.Dto;

import java.util.List;

public record UserDTO(
        String id,
        String userName,
        String profilePic,
        String banner,
        String role,
        String bio,
        String about,
        List<String> demo,
        String location,
        List<String> socialMedia,
        List<String> badges,
        List<String> featuredOn,
        List<String> posts,
        List<String> chats,
        List<String> likedPosts,
        List<CommentedOnDTO> comments,
        List<NotificationsDTO> notifications,
        int followersCount,
        int followingCount,
        // Only on /user/me: shows the Admin link (the server checks every admin request itself)
        boolean admin,
        // Only on /user/me, while you're timed out (ISO time it ends)
        String timedOutUntil,
        // Only on /user/me: user names you've blocked (apps hide their posts, comments, messages)
        List<String> blocked
        
) {

}
