package Feat.FeatureMe.Controller;


import Feat.FeatureMe.config.AuthUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.web.PagedModel;
import org.springframework.messaging.handler.annotation.DestinationVariable;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.handler.annotation.SendTo;
import java.security.Principal;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import Feat.FeatureMe.Dto.MostRecentChatDTO;
import Feat.FeatureMe.Dto.CreateChatRequest;
import Feat.FeatureMe.Dto.FileUploadResponse;
import Feat.FeatureMe.Entity.ChatMessage;
import Feat.FeatureMe.Entity.Chats;
import Feat.FeatureMe.Entity.User;
import Feat.FeatureMe.Service.ChatService;

import Feat.FeatureMe.Service.UserService;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;




@RestController
@RequestMapping("/api/chats")
public class ChatController {
    @Autowired
    private UserService userService;
    @Autowired
    private ChatService chatService;
    @Autowired
    private SimpMessagingTemplate messagingTemplate;
    @Autowired(required = false)
    private Feat.FeatureMe.Service.BlockService blocks;

    /** You can't start a chat with, add, or message someone across a block */
    private void requireNoBlock(String userName, java.util.Collection<String> others) {
        if (blocks != null) blocks.requireNotBlockedWithAny(userName, others);
    }

    /** One-to-one chats only: in a group, the blocker's app hides the messages */
    private void requireNoBlockInDirectChat(String chatRoomId, String sender) {
        if (blocks == null) return;
        java.util.List<String> members = chatService.chatMembers(chatRoomId);
        if (members.size() == 2) requireNoBlock(sender, members);
    }


    @PostMapping("/create")
    public Chats createChat(@RequestBody CreateChatRequest req) {
        try {
            // Get the authenticated user
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            if (!AuthUtils.isLoggedIn(authentication)) {
                throw new RuntimeException("User not authenticated - please log in again");
            }
            
            String email = authentication.getName(); // This is the email from JWT token
            User user = userService.findByUsernameOrEmail(email)
                .orElseThrow(() -> new RuntimeException("User not found: " + email + " - account may have been deleted"));
            
            requireNoBlock(user.getUserName(), req.users());
            return chatService.createChat(user, req.users(), req.chatname());
        } catch (Feat.FeatureMe.Service.SaleException e) {
            throw e;
        } catch (Exception e) {
            System.err.println("Error creating chat with users " + req.users() + ": " + e.getMessage());
            e.printStackTrace();
            throw new RuntimeException("Failed to create chat: " + e.getMessage());
        }
    }

    

    @GetMapping("/{chatRoomId}/messages/paged")
    public java.util.List<ChatMessage> getChatMessagesPaged(@PathVariable String chatRoomId, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "15") int size) {
        try {
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            if (!AuthUtils.isLoggedIn(authentication)) {
                throw new RuntimeException("User not authenticated - please log in again");
            }
            String email = authentication.getName();
            User user = userService.findByUsernameOrEmail(email)
                .orElseThrow(() -> new RuntimeException("User not found: " + email + " - account may have been deleted"));

            return chatService.getChatMessagesPaged(chatRoomId, user, page, size);
        } catch (Exception e) {
            System.err.println("Error getting paged chat messages for room " + chatRoomId + ": " + e.getMessage());
            e.printStackTrace();
            throw new RuntimeException("Failed to retrieve chat messages: " + e.getMessage());
        }
    }

    @GetMapping("/get/chats")
    public PagedModel<MostRecentChatDTO> getChats(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "5") int size) {
    // Get the authenticated user
    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    if (!AuthUtils.isLoggedIn(authentication)) {
        throw new RuntimeException("User not authenticated - please log in again");
    }
    
    String email = authentication.getName(); // This is the email from JWT token
    User user = userService.findByUsernameOrEmail(email)
        .orElseThrow(() -> new RuntimeException("User not found: " + email + " - account may have been deleted"));
        return chatService.getChats(user, page, size);
    }

    @PostMapping("/{chatRoomId}/users")
    public Chats addUserToChat(@PathVariable String chatRoomId, @RequestParam String username) {
        try {
            // Get the authenticated user
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            if (!AuthUtils.isLoggedIn(authentication)) {
                throw new RuntimeException("User not authenticated - please log in again");
            }
            
            String email = authentication.getName();
            User user = userService.findByUsernameOrEmail(email)
                .orElseThrow(() -> new RuntimeException("User not found: " + email + " - account may have been deleted"));
            
            requireNoBlock(user.getUserName(), java.util.List.of(username));
            return chatService.addUserToChat(chatRoomId, username, user);
        } catch (Feat.FeatureMe.Service.SaleException e) {
            throw e;
        } catch (Exception e) {
            System.err.println("Error adding user to chat " + chatRoomId + ": " + e.getMessage());
            e.printStackTrace();
            throw new RuntimeException("Failed to add user to chat: " + e.getMessage());
        }
    }

    @DeleteMapping("/{chatRoomId}/users/{username}")
    public Chats removeUserFromChat(@PathVariable String chatRoomId, @PathVariable String username) {
        try {
            // Get the authenticated user
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            if (!AuthUtils.isLoggedIn(authentication)) {
                throw new RuntimeException("User not authenticated - please log in again");
            }
            
            String email = authentication.getName();
            User user = userService.findByUsernameOrEmail(email)
                .orElseThrow(() -> new RuntimeException("User not found: " + email + " - account may have been deleted"));
            
            return chatService.removeUserFromChat(chatRoomId, username, user);
        } catch (Exception e) {
            System.err.println("Error removing user from chat " + chatRoomId + ": " + e.getMessage());
            e.printStackTrace();
            throw new RuntimeException("Failed to remove user from chat: " + e.getMessage());
        }
    }

    @PostMapping("/{chatRoomId}/files")
    public FileUploadResponse uploadFile(@PathVariable String chatRoomId, @RequestParam("file") MultipartFile file) {
        try {
            // Get the authenticated user
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            if (!AuthUtils.isLoggedIn(authentication)) {
                throw new RuntimeException("User not authenticated - please log in again");
            }
            
            String email = authentication.getName();
            User user = userService.findByUsernameOrEmail(email)
                .orElseThrow(() -> new RuntimeException("User not found: " + email + " - account may have been deleted"));
            
            // Upload file and get the response
            if (chatService.isUserInChat(chatRoomId, user.getUserName())) requireNoBlockInDirectChat(chatRoomId, user.getUserName());
            FileUploadResponse response = chatService.uploadFileToChat(chatRoomId, file, user);
            
            // Send WebSocket message to notify all users in the chat about the file upload
            ChatMessage fileMessage = chatService.getLastMessageForChat(chatRoomId);
            if (fileMessage != null) {
                // Ensure the message has all required fields for WebSocket
                fileMessage.setChatRoomId(chatRoomId);
                messagingTemplate.convertAndSend("/topic/chat/" + chatRoomId, fileMessage);
            }
            
            return response;
        } catch (Feat.FeatureMe.Service.SaleException e) {
            throw e;
        } catch (Exception e) {
            System.err.println("Error uploading file to chat " + chatRoomId + ": " + e.getMessage());
            e.printStackTrace();
            throw new RuntimeException("Failed to upload file: " + e.getMessage());
        }
    }

    @PostMapping("/{chatRoomId}/photo")
    public Chats updateChatPhoto(@PathVariable String chatRoomId, @RequestParam("photoUrl") String photoUrl) {
        try {
            // Get the authenticated user
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            if (!AuthUtils.isLoggedIn(authentication)) {
                throw new RuntimeException("User not authenticated - please log in again");
            }
            
            String email = authentication.getName();
            User user = userService.findByUsernameOrEmail(email)
                .orElseThrow(() -> new RuntimeException("User not found: " + email + " - account may have been deleted"));
            
            return chatService.updateChatPhoto(chatRoomId, photoUrl, user);
        } catch (Exception e) {
            System.err.println("Error updating chat photo for chat " + chatRoomId + ": " + e.getMessage());
            e.printStackTrace();
            throw new RuntimeException("Failed to update chat photo: " + e.getMessage());
        }
    }

    @DeleteMapping("/{chatRoomId}")
    public boolean deleteChat(@PathVariable String chatRoomId) {
        try {
            // Get the authenticated user
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            if (!AuthUtils.isLoggedIn(authentication)) {
                throw new RuntimeException("User not authenticated - please log in again");
            }
            
            String email = authentication.getName();
            User user = userService.findByUsernameOrEmail(email)
                .orElseThrow(() -> new RuntimeException("User not found: " + email + " - account may have been deleted"));
            
            // Check if user is part of this chat before allowing deletion
            if (!chatService.isUserInChat(chatRoomId, user.getUserName())) {
                throw new SecurityException("User " + user.getUserName() + " is not authorized to delete chat room " + chatRoomId);
            }
            
            return chatService.deleteChatRoom(chatRoomId);
        } catch (Exception e) {
            System.err.println("Error deleting chat " + chatRoomId + ": " + e.getMessage());
            e.printStackTrace();
            throw new RuntimeException("Failed to delete chat: " + e.getMessage());
        }
    }

    
    
    
    // ---- STOMP handlers ----
    // The acting user always comes from the authenticated WebSocket session (see
    // WebSocketAuthInterceptor), never from the message body, and must be in the chat.

    @MessageMapping("/chat/{chatRoomId}/add")
    @SendTo("/topic/chat/{chatRoomId}")
    public ChatMessage addUser(@Payload ChatMessage chatMessage, @DestinationVariable String chatRoomId, Principal principal) {
        User adder = requireChatMember(principal, chatRoomId);

        if (chatMessage.getType() != ChatMessage.MessageType.JOIN) {
            throw new SecurityException("Wrong Message Type: " + chatMessage.getType());
        }

        // For JOIN messages the client puts the user being added in "sender"
        String addedUserName = chatMessage.getSender();
        if (addedUserName == null || addedUserName.trim().isEmpty()) {
            throw new SecurityException("User to add is required");
        }
        User userToAdd = userService.findByUsernameOrEmail(addedUserName)
            .orElseThrow(() -> new SecurityException("User to add not found: " + addedUserName));
        requireNoBlock(adder.getUserName(), java.util.List.of(userToAdd.getUserName()));

        return chatService.joinChat(chatRoomId, userToAdd.getUserName(), adder.getUserName());
    }

    @MessageMapping("/chat/{chatRoomId}/send")
    @SendTo("/topic/chat/{chatRoomId}")
    public ChatMessage sendMessage(@Payload ChatMessage chatMessage, @DestinationVariable String chatRoomId, Principal principal) {
        User sender = requireChatMember(principal, chatRoomId);
        requireNoBlockInDirectChat(chatRoomId, sender.getUserName());

        chatMessage.setSender(sender.getUserName());
        chatMessage.setAddedBy(null);
        chatMessage.setType(ChatMessage.MessageType.CHAT);
        // Always a new message: an id from the client would overwrite an existing one
        chatMessage.setId(null);
        requireValidText(chatMessage.getMessage());

        return chatService.sendMessage(chatMessage, chatRoomId);
    }

    @MessageMapping("/chat/{chatRoomId}/leave")
    @SendTo("/topic/chat/{chatRoomId}")
    public ChatMessage leaveChat(@Payload ChatMessage chatMessage, @DestinationVariable String chatRoomId, Principal principal) {
        User user = requireChatMember(principal, chatRoomId);

        if (chatMessage.getType() != ChatMessage.MessageType.LEAVE) {
            throw new SecurityException("Wrong Message Type: " + chatMessage.getType());
        }

        return chatService.leaveChat(chatRoomId, user.getUserName(), user.getUserName());
    }

    static final int MAX_MESSAGE_LENGTH = 4000;

    /**
     * Text messages can't be empty or huge, and can't carry the markers the server uses for
     * files and chat photos (the apps would show them as an attachment linking anywhere).
     */
    static void requireValidText(String text) {
        if (text == null || text.isBlank()) throw new IllegalArgumentException("Message is empty");
        if (text.length() > MAX_MESSAGE_LENGTH) throw new IllegalArgumentException("Message is too long");
        if (text.contains("FILE_URL:") || text.contains("PHOTO_URL:") || text.contains("FILE_SIZE:")) {
            throw new IllegalArgumentException("Message can't contain that text");
        }
    }

    private User requireChatMember(Principal principal, String chatRoomId) {
        if (principal == null) {
            throw new SecurityException("Not authenticated");
        }
        User user = userService.findByUsernameOrEmail(principal.getName())
            .orElseThrow(() -> new SecurityException("User not found"));
        if (!chatService.isUserInChat(chatRoomId, user.getUserName())) {
            throw new SecurityException("Not a member of this chat");
        }
        return user;
    }
}
