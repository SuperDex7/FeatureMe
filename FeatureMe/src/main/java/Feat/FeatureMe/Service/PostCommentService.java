package Feat.FeatureMe.Service;

import Feat.FeatureMe.Dto.CommentDTO;
import Feat.FeatureMe.Entity.PostComment;
import Feat.FeatureMe.Entity.User;
import Feat.FeatureMe.Repository.PostCommentRepository;
import Feat.FeatureMe.Repository.UserRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class PostCommentService {
    
    private final PostCommentRepository postCommentRepository;
    private final UserRepository userRepository;
    private final org.springframework.data.mongodb.core.MongoTemplate mongoTemplate;
    
    public PostCommentService(PostCommentRepository postCommentRepository, UserRepository userRepository,
            org.springframework.data.mongodb.core.MongoTemplate mongoTemplate) {
        this.mongoTemplate = mongoTemplate;
        this.postCommentRepository = postCommentRepository;
        this.userRepository = userRepository;
    }
    
    /**
     * Add a comment to a post
     */
    public PostComment addComment(String postId, String userName, String commentText) {
        // Verify user exists
        userRepository.findByUserName(userName)
            .orElseThrow(() -> new IllegalArgumentException("User not found"));
        
        Instant now = Instant.now();
        
        PostComment newComment = new PostComment(
            postId,
            userName,
            commentText,
            now
        );
        
        return postCommentRepository.save(newComment);
    }
    
    /**
     * Get paginated comments for a specific post
     */
    public Page<CommentDTO> getPostComments(String postId, int page, int size) {
        Pageable pageable = PageRequest.of(page, size);
        Page<PostComment> commentsPage = postCommentRepository.findByPostIdOrderByTimeDesc(postId, pageable);
        
        Map<String, String> pics = profilePicsFor(commentsPage.getContent());
        return commentsPage.map(item -> convertToCommentDTO(item, pics));
    }
    
    /**
     * Get total comment count for a post
     */
    public long getTotalComments(String postId) {
        return postCommentRepository.countByPostId(postId);
    }
    
    /**
     * Get recent comments for a post (for post DTOs)
     */
    public List<CommentDTO> getRecentComments(String postId, int limit) {
        Pageable pageable = PageRequest.of(0, limit);
        Page<PostComment> commentsPage = postCommentRepository.findByPostIdOrderByTimeDesc(postId, pageable);
        
        Map<String, String> pics = profilePicsFor(commentsPage.getContent());
        return commentsPage.getContent()
                .stream()
                .map(item -> convertToCommentDTO(item, pics))
                .collect(Collectors.toList());
    }
    
    /**
     * Delete a specific comment by comment ID
     * Returns the deleted comment for cleanup purposes, or null if not found/unauthorized
     */
    public PostComment deleteCommentById(String commentId, String userName) {
        Optional<PostComment> commentOpt = postCommentRepository.findById(commentId);
        
        if (commentOpt.isPresent()) {
            PostComment comment = commentOpt.get();
            
            // Verify the user owns this comment
            if (comment.getUserName().equals(userName)) {
                postCommentRepository.deleteById(commentId);
                return comment;
            }
        }
        
        return null;
    }
    
    /**
     * Delete all comments for a post (when post is deleted)
     */
    public void deleteCommentsForPost(String postId) {
        postCommentRepository.deleteByPostId(postId);
    }
    
    /**
     * Get comments by a specific user (for user analytics)
     */
    public Page<CommentDTO> getUserComments(String userName, int page, int size) {
        Pageable pageable = PageRequest.of(page, size);
        Page<PostComment> commentsPage = postCommentRepository.findByUserNameOrderByTimeDesc(userName, pageable);
        
        Map<String, String> pics = profilePicsFor(commentsPage.getContent());
        return commentsPage.map(item -> convertToCommentDTO(item, pics));
    }
    
    /**
     * Convert PostComment entity to CommentDTO
     */
    private CommentDTO convertToCommentDTO(PostComment postComment, Map<String, String> pics) {
        return new CommentDTO(
            postComment.getId(),
            postComment.getUserName(),
            pics.get(postComment.getUserName()),
            postComment.getComment(),
            postComment.getTime()
        );
    }

    /** Everyone's current profile picture in one query, instead of one per item */
    private Map<String, String> profilePicsFor(java.util.Collection<PostComment> items) {
        List<String> names = items.stream().map(PostComment::getUserName).filter(java.util.Objects::nonNull).distinct().toList();
        Map<String, String> pics = new java.util.HashMap<>();
        if (!names.isEmpty()) {
            for (User user : userRepository.findByUserNameIn(names)) {
                pics.put(user.getUserName(), user.getProfilePic());
            }
        }
        return pics;
    }
    

    /**
     * The newest comments on each of these posts, at most limit each, in one
     * query (plus one for everyone's pictures) instead of two per post.
     */
    public Map<String, List<CommentDTO>> recentComments(List<String> postIds, int limit) {
        Map<String, List<CommentDTO>> result = new java.util.HashMap<>();
        if (postIds.isEmpty()) return result;
        List<org.bson.Document> pipeline = List.of(
            new org.bson.Document("$match", new org.bson.Document("postId", new org.bson.Document("$in", postIds))),
            new org.bson.Document("$group", new org.bson.Document("_id", "$postId").append("recent",
                new org.bson.Document("$topN", new org.bson.Document("n", limit)
                    .append("sortBy", new org.bson.Document("time", -1))
                    .append("output", new org.bson.Document("id", "$_id").append("userName", "$userName").append("comment", "$comment").append("time", "$time"))))));
        Map<String, List<org.bson.Document>> byPost = new java.util.HashMap<>();
        java.util.Set<String> names = new java.util.HashSet<>();
        for (org.bson.Document group : mongoTemplate.getCollection("post_comments").aggregate(pipeline)) {
            List<org.bson.Document> recent = group.getList("recent", org.bson.Document.class);
            byPost.put(String.valueOf(group.get("_id")), recent);
            recent.forEach(d -> { if (d.getString("userName") != null) names.add(d.getString("userName")); });
        }
        Map<String, String> pics = ProfilePics.of(mongoTemplate, names);
        byPost.forEach((postId, recent) -> result.put(postId,
            recent.stream().map(d -> new CommentDTO(String.valueOf(d.get("id")), d.getString("userName"), pics.get(d.getString("userName")), d.getString("comment"), toInstant(d.get("time")))).collect(Collectors.toList())));
        return result;
    }

    private static Instant toInstant(Object value) {
        return value instanceof java.util.Date date ? date.toInstant() : (Instant) value;
    }
}
