package Feat.FeatureMe.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

import org.bson.Document;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.annotation.PreDestroy;

/**
 * Phone push notifications, sent through Expo's push service (which passes
 * them on to Apple).
 *
 * The app registers its Expo push token after login (push_tokens: one
 * document per device, keyed by the token). Each person can switch kinds of
 * push off (push_settings, keyed by user name); everything is on until they
 * do. Pushes are sent in the background so nothing waits on Expo, and a
 * token Expo says is no longer valid (app deleted, notifications turned off
 * for good) is removed.
 *
 * So nobody can flood someone's phone, pushes are limited (counted in
 * push_limits, which MongoDB empties as the counts expire); see
 * {@link #notTooMany}. Only the push is held back: the notification still
 * shows in Activity.
 */
@Service
public class PushService {

    /** What a push is about; each can be switched off in the app */
    public enum Kind {
        MESSAGES, FEATURES, SALES, COMMENTS, LIKES, FOLLOWS, DOWNLOADS;

        public String key() {
            return name().toLowerCase();
        }

        static Kind fromKey(String key) {
            for (Kind k : values()) if (k.key().equals(key)) return k;
            return null;
        }
    }

    static final String TOKENS = "push_tokens";
    static final String SETTINGS = "push_settings";
    static final String LIMITS = "push_limits";
    /** Most devices kept per account; older ones are dropped */
    static final int MAX_DEVICES = 10;
    private static final int BATCH = 100; // Expo's limit per request
    private static final int MAX_BODY = 180;
    private static final Pattern TOKEN = Pattern.compile("^Expo(nent)?PushToken\\[[A-Za-z0-9_\\-]{10,100}\\]$");
    private static final URI EXPO = URI.create("https://exp.host/--/api/v2/push/send");

    private final MongoTemplate mongo;
    private final boolean enabled;
    private final String accessToken;
    private final HttpClient http;
    private final ObjectMapper json = new ObjectMapper();
    private final ExecutorService executor = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "push-sender");
        t.setDaemon(true);
        return t;
    });

    @Autowired
    public PushService(MongoTemplate mongo,
            @Value("${push.enabled:true}") boolean enabled,
            @Value("${push.expo-access-token:}") String accessToken) {
        this(mongo, enabled, accessToken, HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
    }

    PushService(MongoTemplate mongo, boolean enabled, String accessToken, HttpClient http) {
        this.mongo = mongo;
        this.enabled = enabled;
        this.accessToken = accessToken == null ? "" : accessToken.trim();
        this.http = http;
    }

    @PreDestroy
    void stop() {
        executor.shutdown();
    }

    // ------------------------------------------------------------------
    // Devices
    // ------------------------------------------------------------------

    public static boolean isValidToken(String token) {
        return token != null && TOKEN.matcher(token).matches();
    }

    /**
     * This device now gets this account's pushes. A device that was logged in
     * as someone else moves over, so a shared phone never shows the previous
     * person's messages.
     */
    public void register(String userName, String token, String platform, Instant now) {
        if (!isValidToken(token)) throw new SaleException(HttpStatus.BAD_REQUEST, "That isn't a valid push token.");
        String safePlatform = "android".equals(platform) ? "android" : "ios";
        mongo.upsert(new Query(Criteria.where("_id").is(token)),
            new Update().set("userName", userName).set("platform", safePlatform).set("updatedAt", now),
            TOKENS);
        // Keep only their newest devices
        List<Document> devices = mongo.find(new Query(Criteria.where("userName").is(userName))
            .with(Sort.by(Sort.Direction.DESC, "updatedAt")).skip(MAX_DEVICES), Document.class, TOKENS);
        if (!devices.isEmpty()) {
            List<Object> old = devices.stream().map(d -> d.get("_id")).toList();
            mongo.remove(new Query(Criteria.where("_id").in(old)), TOKENS);
        }
    }

    /** Logging out on a device stops its pushes */
    public void unregister(String userName, String token) {
        if (token == null) return;
        mongo.remove(new Query(Criteria.where("_id").is(token).and("userName").is(userName)), TOKENS);
    }

    /** Account deleted */
    public void removeAllFor(String userName) {
        mongo.remove(new Query(Criteria.where("userName").is(userName)), TOKENS);
        mongo.remove(new Query(Criteria.where("_id").is(userName)), SETTINGS);
    }

    // ------------------------------------------------------------------
    // Settings
    // ------------------------------------------------------------------

    /** Which kinds of push they get: { "messages": true, "likes": false, ... } */
    public Map<String, Boolean> settings(String userName) {
        Document saved = mongo.findById(userName, Document.class, SETTINGS);
        Map<String, Boolean> result = new LinkedHashMap<>();
        for (Kind k : Kind.values()) {
            Object value = saved == null ? null : saved.get(k.key());
            result.put(k.key(), !(value instanceof Boolean b) || b);
        }
        return result;
    }

    /** Changes only the kinds given; unknown names are ignored */
    public Map<String, Boolean> updateSettings(String userName, Map<String, Boolean> changes) {
        Update update = new Update();
        boolean any = false;
        if (changes != null) {
            for (Map.Entry<String, Boolean> e : changes.entrySet()) {
                if (Kind.fromKey(e.getKey()) != null && e.getValue() != null) {
                    update.set(e.getKey(), e.getValue());
                    any = true;
                }
            }
        }
        if (any) mongo.upsert(new Query(Criteria.where("_id").is(userName)), update, SETTINGS);
        return settings(userName);
    }

    /** Of these people, who wants this kind of push */
    Set<String> wanting(Collection<String> userNames, Kind kind) {
        Set<String> result = new HashSet<>(userNames);
        if (result.isEmpty()) return result;
        Query off = new Query(Criteria.where("_id").in(result).and(kind.key()).is(false));
        off.fields().include("_id");
        mongo.find(off, Document.class, SETTINGS).forEach(d -> result.remove(String.valueOf(d.get("_id"))));
        return result;
    }

    // ------------------------------------------------------------------
    // Sending
    // ------------------------------------------------------------------

    /**
     * Sends a push to these people's phones, in the background.
     *
     * @param actor who caused it (null for FeatureMe itself), for the limits
     * @param ref   what it's about (post id, chat id), for the limits
     * @param url   the app screen it opens, e.g. /post/123 or /chat/abc
     * @param data  anything else the app needs (e.g. chatId), may be null
     */
    public void send(Collection<String> userNames, Kind kind, String actor, String ref, String title, String body,
            String url, Map<String, String> data) {
        if (!enabled || userNames == null || userNames.isEmpty() || kind == null) return;
        List<String> recipients = userNames.stream().filter(n -> n != null && !n.isBlank()).distinct().toList();
        if (recipients.isEmpty()) return;
        try {
            executor.execute(() -> deliver(recipients, kind, actor, ref, title, body, url, data));
        } catch (RuntimeException e) {
            System.err.println("Push not queued: " + e.getMessage());
        }
    }

    public void send(String userName, Kind kind, String actor, String ref, String title, String body, String url) {
        send(userName == null ? List.of() : List.of(userName), kind, actor, ref, title, body, url, null);
    }

    // ------------------------------------------------------------------
    // Limits
    // ------------------------------------------------------------------

    /** The same thing again (like, unlike, like; follow, unfollow, follow; downloading twice): one push a day */
    static final Duration REPEAT_WINDOW = Duration.ofHours(24);
    /** Comments by one person on one post: one push per 10 minutes */
    static final Duration COMMENT_WINDOW = Duration.ofMinutes(10);
    /** One chat: up to 10 pushes a minute, then quiet until the next minute */
    static final int CHAT_PER_MINUTE = 10;
    /** From one person, in all (likes on many posts, follow requests, ...): 20 an hour */
    static final int FROM_ONE_PERSON_PER_HOUR = 20;
    /** Everything except messages and sales: 60 an hour */
    static final int TOTAL_PER_HOUR = 60;

    /**
     * Of these people, who can be pushed this without it being too many.
     * Sales always go through (they're money, and nobody can fake them);
     * messages are only limited per chat, since a real conversation can be
     * long.
     */
    List<String> notTooMany(List<String> recipients, Kind kind, String actor, String ref, Instant now) {
        if (kind == Kind.SALES) return recipients;
        boolean fromPerson = actor != null && !actor.isBlank() && !"System".equals(actor) && !"FeatureMe".equals(actor);
        String about = ref == null ? "" : ref;
        return recipients.stream().filter(to -> switch (kind) {
            case MESSAGES -> under("chat|" + to + "|" + about, CHAT_PER_MINUTE, Duration.ofMinutes(1), now);
            default -> {
                boolean repeatOk = !fromPerson || switch (kind) {
                    case LIKES, FOLLOWS, DOWNLOADS ->
                        under("same|" + to + "|" + kind.key() + "|" + actor + "|" + about, 1, REPEAT_WINDOW, now);
                    case COMMENTS -> under("same|" + to + "|comments|" + actor + "|" + about, 1, COMMENT_WINDOW, now);
                    default -> true;
                };
                yield repeatOk
                    && (!fromPerson || under("from|" + to + "|" + actor, FROM_ONE_PERSON_PER_HOUR, Duration.ofHours(1), now))
                    && under("all|" + to, TOTAL_PER_HOUR, Duration.ofHours(1), now);
            }
        }).toList();
    }

    /**
     * Counts one more under this key in the current window (fixed windows:
     * the hour, the day, ...) and says whether it's still within max. If the
     * count can't be read the push goes out: better one too many than none.
     */
    boolean under(String key, int max, Duration window, Instant now) {
        try {
            long bucket = now.toEpochMilli() / window.toMillis();
            Document count = mongo.findAndModify(
                new Query(Criteria.where("_id").is(key + "|" + bucket)),
                new Update().inc("n", 1).setOnInsert("expireAt", java.util.Date.from(now.plus(window.multipliedBy(2)))),
                FindAndModifyOptions.options().upsert(true).returnNew(true),
                Document.class, LIMITS);
            return count == null || !(count.get("n") instanceof Number n) || n.intValue() <= max;
        } catch (Exception e) {
            return true;
        }
    }

    /**
     * A new chat message, to everyone else in the chat who hasn't blocked the
     * sender. In a one-to-one chat the title is the sender; in a group it's
     * the chat's name and the text starts with who sent it.
     */
    public void sendChatMessage(String chatId, String chatName, Collection<String> members, String sender, String preview) {
        if (!enabled || chatId == null || members == null || sender == null) return;
        List<String> others = members.stream().filter(m -> m != null && !m.equals(sender)).distinct().toList();
        if (others.isEmpty()) return;
        boolean group = members.size() > 2;
        String title = group && chatName != null && !chatName.isBlank() ? chatName : sender;
        String body = group ? sender + ": " + preview : preview;
        String url = "/chat/" + java.net.URLEncoder.encode(chatId, java.nio.charset.StandardCharsets.UTF_8);
        try {
            executor.execute(() -> {
                List<String> blockedSender = mongo.find(new Query(Criteria.where("blocker").in(others).and("blocked").is(sender)),
                    Document.class, "blocks").stream().map(d -> String.valueOf(d.get("blocker"))).toList();
                List<String> recipients = others.stream().filter(o -> !blockedSender.contains(o)).toList();
                if (!recipients.isEmpty()) deliver(recipients, Kind.MESSAGES, sender, chatId, title, body, url, Map.of("chatId", chatId));
            });
        } catch (RuntimeException e) {
            System.err.println("Push not queued: " + e.getMessage());
        }
    }

    /** What a chat message says in a push: its text, or what kind of file it was */
    public static String chatPreview(String message, boolean file) {
        if (!file) return message == null ? "" : message;
        String lower = message == null ? "" : message.toLowerCase();
        int marker = lower.indexOf(" | file_url:");
        String name = marker > 0 ? lower.substring(0, marker) : lower;
        if (name.matches(".*\\.(jpe?g|png|gif|webp|heic)$")) return "Sent a photo";
        if (name.matches(".*\\.(mp3|wav|m4a|aac|flac|ogg)$")) return "Sent an audio file";
        if (name.matches(".*\\.(mp4|mov|m4v|webm)$")) return "Sent a video";
        return "Sent a file";
    }

    void deliver(List<String> recipients, Kind kind, String actor, String ref, String title, String body, String url,
            Map<String, String> data) {
        try {
            Set<String> wanting = wanting(recipients, kind);
            if (wanting.isEmpty()) return;
            wanting = new HashSet<>(notTooMany(new ArrayList<>(wanting), kind, actor, ref, Instant.now()));
            if (wanting.isEmpty()) return;
            Query query = new Query(Criteria.where("userName").in(wanting));
            List<String> tokens = mongo.find(query, Document.class, TOKENS).stream()
                .map(d -> String.valueOf(d.get("_id"))).toList();
            if (tokens.isEmpty()) return;

            Map<String, Object> payload = new LinkedHashMap<>();
            if (data != null) payload.putAll(data);
            if (url != null) payload.put("url", url);
            payload.put("kind", kind.key());

            for (int i = 0; i < tokens.size(); i += BATCH) {
                List<String> batch = tokens.subList(i, Math.min(tokens.size(), i + BATCH));
                List<Map<String, Object>> messages = new ArrayList<>();
                for (String token : batch) {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("to", token);
                    if (title != null && !title.isBlank()) m.put("title", title);
                    m.put("body", shorten(body));
                    m.put("data", payload);
                    m.put("sound", "default");
                    m.put("priority", "high");
                    messages.add(m);
                }
                post(batch, messages);
            }
        } catch (Exception e) {
            System.err.println("Push failed (" + kind + "): " + e.getMessage());
        }
    }

    private void post(List<String> tokens, List<Map<String, Object>> messages) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(EXPO)
            .timeout(Duration.ofSeconds(15))
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(messages)));
        if (!accessToken.isEmpty()) request.header("Authorization", "Bearer " + accessToken);
        HttpResponse<String> response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() / 100 != 2) {
            System.err.println("Expo push returned " + response.statusCode() + ": " + shorten(response.body()));
            return;
        }
        removeDeadTokens(tokens, response.body());
    }

    /** Expo answers with one ticket per message, in order; DeviceNotRegistered means the token is gone for good */
    void removeDeadTokens(List<String> tokens, String responseBody) {
        try {
            JsonNode tickets = json.readTree(responseBody).path("data");
            List<String> dead = new ArrayList<>();
            for (int i = 0; i < tickets.size() && i < tokens.size(); i++) {
                JsonNode ticket = tickets.get(i);
                if ("error".equals(ticket.path("status").asText())
                        && "DeviceNotRegistered".equals(ticket.path("details").path("error").asText())) {
                    dead.add(tokens.get(i));
                }
            }
            if (!dead.isEmpty()) mongo.remove(new Query(Criteria.where("_id").in(dead)), TOKENS);
        } catch (Exception e) {
            System.err.println("Couldn't read Expo's push response: " + e.getMessage());
        }
    }

    static String shorten(String text) {
        if (text == null) return "";
        String clean = text.replaceAll("\\s+", " ").trim();
        return clean.length() <= MAX_BODY ? clean : clean.substring(0, MAX_BODY - 1) + "…";
    }
}
