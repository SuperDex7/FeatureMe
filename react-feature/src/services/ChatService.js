import api from './AuthService';
import { currentSocket, getSocket, isSocketConnected } from './liveUpdates';

// Chat Service for handling all chat-related API calls
export const ChatService = {
    // Create a new chat
    createChat: (users, chatName) => {
        return api.post('/chats/create', {
            users: users,
            chatname: chatName
        });
    },

    // Get all chats for the current user (paginated)
    getChats: (page = 0, size = 10) => {
        return api.get(`/chats/get/chats?page=${page}&size=${size}`);
    },

    // Get messages for a specific chat room
    getChatMessages: (chatRoomId) => {
        return api.get(`/chats/${chatRoomId}/messages`);
    },

    // Get paged messages for infinite scroll (oldest-first order within page)
    getChatMessagesPaged: (chatRoomId, page = 0, size = 15) => {
        return api.get(`/chats/${chatRoomId}/messages/paged?page=${page}&size=${size}`);
    },

    // Add a user to a chat
    addUserToChat: (chatRoomId, username) => {
        return api.post(`/chats/${chatRoomId}/users?username=${username}`);
    },

    // Remove a user from a chat
    removeUserFromChat: (chatRoomId, username) => {
        return api.delete(`/chats/${chatRoomId}/users/${username}`);
    },

    // Upload a file to a chat
    uploadFileToChat: (chatRoomId, file) => {
        const formData = new FormData();
        formData.append('file', file);
        
        return api.post(`/chats/${chatRoomId}/files`, formData, {
            headers: {
                'Content-Type': 'multipart/form-data',
            },
        });
    },

    // Update chat photo
    updateChatPhoto: (chatRoomId, photoUrl) => {
        return api.post(`/chats/${chatRoomId}/photo`, null, {
            params: {
                photoUrl: photoUrl
            }
        });
    }
};

// Real-time chat, over the page's shared WebSocket (services/liveUpdates.js).
// Chats you're subscribed to are subscribed again after a reconnect.
export class ChatWebSocketService {
    constructor() {
        this.release = null;
        this.subscriptions = new Map();
        this.messageHandlers = new Map();
        this.resubscribe = () => {
            const handlers = [...this.messageHandlers];
            this.subscriptions.clear();
            handlers.forEach(([chatRoomId, handler]) => this.subscribeToChat(chatRoomId, handler));
        };
    }

    get stompClient() {
        return currentSocket();
    }

    get isConnected() {
        return this.release !== null && isSocketConnected();
    }

    // Connect (shares the socket that live notifications already use)
    async connect() {
        if (this.release) return;
        const { release } = await getSocket(this.resubscribe);
        this.release = release;
    }

    // Done with chats: drop chat subscriptions; the socket stays for notifications
    disconnect() {
        this.subscriptions.forEach((subscription) => {
            try { subscription.unsubscribe(); } catch { /* socket already gone */ }
        });
        this.subscriptions.clear();
        this.messageHandlers.clear();
        if (this.release) this.release();
        this.release = null;
    }

    // Subscribe to a chat room
    subscribeToChat(chatRoomId, messageHandler) {
        this.messageHandlers.set(chatRoomId, messageHandler);
        if (!this.isConnected || !this.stompClient) return; // subscribed on reconnect

        const subscription = this.stompClient.subscribe(`/topic/chat/${chatRoomId}`, (message) => {
            try {
                const chatMessage = JSON.parse(message.body);
                messageHandler(chatMessage);
            } catch (error) {
                console.error('Error parsing chat message:', error);
            }
        });

        this.subscriptions.set(chatRoomId, subscription);
    }

    // Unsubscribe from a chat room
    unsubscribeFromChat(chatRoomId) {
        const subscription = this.subscriptions.get(chatRoomId);
        if (subscription) {
            try { subscription.unsubscribe(); } catch { /* socket already gone */ }
            this.subscriptions.delete(chatRoomId);
        }
        this.messageHandlers.delete(chatRoomId);
    }

    // Send a message to a chat room
    sendMessage(chatRoomId, message, sender) {
        if (!this.isConnected || !this.stompClient) {
            console.error('WebSocket not connected');
            return;
        }

        const chatMessage = {
            message: message,
            sender: sender,
            chatRoomId: chatRoomId,
            type: 'CHAT'
        };

        this.stompClient.send(`/app/chat/${chatRoomId}/send`, {}, JSON.stringify(chatMessage));
    }

    // Add a user to a chat room
    addUserToChat(chatRoomId, usernameToAdd, currentUsername) {
        if (!this.isConnected || !this.stompClient) {
            console.error('WebSocket not connected');
            return;
        }

        const chatMessage = {
            sender: usernameToAdd, // The user being added
            addedBy: currentUsername, // The user doing the adding
            chatRoomId: chatRoomId,
            type: 'JOIN'
        };

        this.stompClient.send(`/app/chat/${chatRoomId}/add`, {}, JSON.stringify(chatMessage));
    }

    // Leave a chat room
    leaveChat(chatRoomId, username) {
        if (!this.isConnected || !this.stompClient) {
            console.error('WebSocket not connected');
            return;
        }

        const chatMessage = {
            sender: username,
            chatRoomId: chatRoomId,
            type: 'LEAVE'
        };

        this.stompClient.send(`/app/chat/${chatRoomId}/leave`, {}, JSON.stringify(chatMessage));
    }

    // Check if connected
    isWebSocketConnected() {
        return this.isConnected;
    }
}

// Export a singleton instance
export const chatWebSocketService = new ChatWebSocketService();
