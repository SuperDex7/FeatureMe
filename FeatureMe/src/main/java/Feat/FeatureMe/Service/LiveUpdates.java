package Feat.FeatureMe.Service;

import java.util.Map;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

import Feat.FeatureMe.Dto.NotificationsDTO;

/**
 * Tells someone's open web pages that something changed for them, over the
 * same WebSocket the chat uses. Each person has their own topic, which only
 * they can subscribe to (see WebSocketAuthInterceptor). Best effort: if it
 * fails, pages still catch up the next time they load.
 */
@Component
public class LiveUpdates {

    public static final String TOPIC_PREFIX = "/topic/live/";

    // Provider: the template is made by the WebSocket config, which needs
    // services that use this
    private final ObjectProvider<SimpMessagingTemplate> template;

    public LiveUpdates(ObjectProvider<SimpMessagingTemplate> template) {
        this.template = template;
    }

    public static String topicFor(String userName) {
        return TOPIC_PREFIX + userName;
    }

    /** A new notification, to show straight away */
    public void notification(String userName, NotificationsDTO notification) {
        send(userName, Map.of("type", "NOTIFICATION", "notification", notification));
    }

    /** Some of their notifications were removed: reload the list */
    public void notificationsChanged(String userName) {
        send(userName, Map.of("type", "NOTIFICATIONS_CHANGED"));
    }

    /** How many feature requests are waiting for them */
    public void requests(String userName, long count) {
        send(userName, Map.of("type", "REQUESTS", "count", count));
    }

    private void send(String userName, Map<String, Object> event) {
        if (userName == null || userName.isBlank()) return;
        SimpMessagingTemplate t = template.getIfAvailable();
        if (t == null) return;
        try {
            t.convertAndSend(topicFor(userName), (Object) event);
        } catch (RuntimeException e) {
            System.err.println("Live update to @" + userName + " failed: " + e.getMessage());
        }
    }
}
