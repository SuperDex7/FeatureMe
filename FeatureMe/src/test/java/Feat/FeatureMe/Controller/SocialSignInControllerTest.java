package Feat.FeatureMe.Controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Date;
import java.util.Map;
import java.util.Optional;

import org.bson.Document;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import Feat.FeatureMe.Entity.User;
import Feat.FeatureMe.Service.AppleSignInService;
import Feat.FeatureMe.Service.GoogleSignInService;
import Feat.FeatureMe.Service.JwtService;
import Feat.FeatureMe.Service.SaleException;
import Feat.FeatureMe.Service.AdminAccess;
import Feat.FeatureMe.Service.LaunchGate;
import Feat.FeatureMe.Service.UserService;

@DisplayName("Sign in with Apple and Google: accounts")
class SocialSignInControllerTest {

    private AppleSignInService apple;
    private GoogleSignInService google;
    private UserService users;
    private JwtService jwt;
    private MongoTemplate mongo;
    private SocialSignInController controller;
    private MockHttpServletResponse response;

    private static final AppleSignInService.Identity JANE_APPLE =
        new AppleSignInService.Identity("apple-1", "jane@example.com", true, false, "com.featureme.app");
    private static final GoogleSignInService.Identity JANE_GOOGLE =
        new GoogleSignInService.Identity("google-1", "jane@example.com", true, "ios-client");

    @BeforeEach
    void setUp() {
        apple = mock(AppleSignInService.class);
        google = mock(GoogleSignInService.class);
        users = mock(UserService.class);
        jwt = mock(JwtService.class);
        mongo = mock(MongoTemplate.class);
        controller = new SocialSignInController(apple, google, users, jwt, mongo);
        response = new MockHttpServletResponse();
        when(apple.verify("good")).thenReturn(JANE_APPLE);
        when(google.verify("good")).thenReturn(JANE_GOOGLE);
        when(jwt.generateToken(anyString(), any(), anyString())).thenReturn("jwt");
        when(users.findByAppleId(anyString())).thenReturn(Optional.empty());
        when(users.findByGoogleId(anyString())).thenReturn(Optional.empty());
        when(users.findByUsernameOrEmail(anyString())).thenReturn(Optional.empty());
    }

    @AfterEach
    void clearLogin() {
        SecurityContextHolder.clearContext();
    }

    private static User user(String id, String name, String email) {
        User u = new User();
        u.setId(id);
        u.setUserName(name);
        u.setEmail(email);
        u.setRole("USER");
        return u;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> body(ResponseEntity<?> r) {
        return (Map<String, Object>) r.getBody();
    }

    private void loggedInAs(User u) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
            u.getEmail(), null, java.util.List.of(new SimpleGrantedAuthority("ROLE_USER"))));
        when(users.findByUsernameOrEmail(u.getEmail())).thenReturn(Optional.of(u));
    }

    private Document pendingFor(String provider, String providerId) {
        return new Document("_id", "t1").append("provider", provider).append("providerId", providerId)
            .append("email", "jane@example.com").append("expireAt", Date.from(Instant.now().plusSeconds(600)));
    }

    @Test
    @DisplayName("an account linked to that Apple ID or Google account is logged in, with the same token and cookie as a password login")
    void linkedLogsIn() {
        when(users.findByAppleId("apple-1")).thenReturn(Optional.of(user("u1", "jane", "jane@example.com")));
        Map<String, Object> result = body(controller.apple(Map.of("identityToken", "good"), response));
        assertThat(result).containsEntry("status", "logged-in").containsEntry("token", "jwt").containsEntry("username", "jane");
        assertThat(response.getHeader("Set-Cookie")).contains("sessionToken=jwt");

        when(users.findByGoogleId("google-1")).thenReturn(Optional.of(user("u1", "jane", "jane@example.com")));
        assertThat(body(controller.google(Map.of("idToken", "good"), new MockHttpServletResponse())))
            .containsEntry("status", "logged-in");
    }

    @Test
    @DisplayName("an existing account with the same (confirmed) email gets Apple or Google linked, then logs in")
    void sameEmailLinks() {
        User jane = user("u1", "jane", "jane@example.com");
        jane.setEmailConfirmed(true);
        when(users.findByUsernameOrEmail("jane@example.com")).thenReturn(Optional.of(jane));
        when(apple.refreshToken("code", "com.featureme.app")).thenReturn("refresh");
        assertThat(body(controller.apple(Map.of("identityToken", "good", "authorizationCode", "code"), response)))
            .containsEntry("status", "logged-in");
        verify(users).linkApple("u1", "apple-1", "refresh", "com.featureme.app");

        assertThat(body(controller.google(Map.of("idToken", "good"), new MockHttpServletResponse())))
            .containsEntry("status", "logged-in");
        verify(users).linkGoogle("u1", "google-1");
    }

    @Test
    @DisplayName("an older account whose email we never confirmed isn't joined: they're told to log in with the password first")
    void unconfirmedAccountNotLinked() {
        when(users.findByUsernameOrEmail("jane@example.com")).thenReturn(Optional.of(user("u1", "jane", "jane@example.com")));
        assertThatThrownBy(() -> controller.google(Map.of("idToken", "good"), response))
            .isInstanceOf(SaleException.class)
            .hasMessageContaining("Log in with your password, then turn on Google")
            .extracting(e -> ((SaleException) e).status()).isEqualTo(HttpStatus.CONFLICT);
        assertThatThrownBy(() -> controller.apple(Map.of("identityToken", "good"), response))
            .hasMessageContaining("turn on Apple");
        verify(users, never()).linkGoogle(any(), any());
        verify(users, never()).linkApple(any(), any(), any(), any());
        assertThat(response.getHeader("Set-Cookie")).isNull();
    }

    @Test
    @DisplayName("turning on Google while logged in, with the same email, confirms the account's email")
    void linkingConfirms() {
        loggedInAs(user("u1", "jane", "jane@example.com"));
        controller.linkGoogle(Map.of("idToken", "good"));
        verify(users).linkGoogle("u1", "google-1");
        verify(users).confirmEmail("u1");

        // A different email proves nothing about this account's
        User bob = user("u2", "bob", "bob@example.com");
        loggedInAs(bob);
        controller.linkGoogle(Map.of("idToken", "good"));
        verify(users, never()).confirmEmail("u2");
    }

    @Test
    @DisplayName("an email that isn't confirmed is never used to log into someone's account")
    void unverifiedEmailNotLinked() {
        when(google.verify("unverified")).thenReturn(new GoogleSignInService.Identity("google-2", "jane@example.com", false, "ios-client"));
        when(users.findByUsernameOrEmail("jane@example.com")).thenReturn(Optional.of(user("u1", "jane", "jane@example.com")));
        assertThat(body(controller.google(Map.of("idToken", "unverified"), response))).containsEntry("status", "choose-username");
        verify(users, never()).linkGoogle(any(), any());
        assertThat(response.getHeader("Set-Cookie")).isNull();
    }

    @Test
    @DisplayName("someone new with Apple picks a username, then the account is made without a password and logged in")
    void newAppleAccount() {
        when(apple.refreshToken("code", "com.featureme.app")).thenReturn("refresh");
        Map<String, Object> first = body(controller.apple(
            Map.of("identityToken", "good", "authorizationCode", "code", "firstName", "Jane", "lastName", "Doe"), response));
        assertThat(first).containsEntry("status", "choose-username").containsEntry("suggestedUserName", "janedoe");
        ArgumentCaptor<Document> pending = ArgumentCaptor.forClass(Document.class);
        verify(mongo).insert(pending.capture(), eq(SocialSignInController.SIGNUPS));
        String ticket = (String) first.get("ticket");
        assertThat(pending.getValue().getString("_id")).isEqualTo(ticket);

        when(mongo.findById(ticket, Document.class, SocialSignInController.SIGNUPS)).thenReturn(pending.getValue());
        when(users.unusablePassword()).thenReturn("random-hash");
        when(users.createUserWithEncodedPassword(any(User.class))).thenAnswer(call -> call.getArgument(0));
        assertThat(body(controller.create(Map.of("ticket", ticket, "userName", "jane.doe"), response)))
            .containsEntry("status", "logged-in").containsEntry("username", "jane.doe");

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(users).createUserWithEncodedPassword(saved.capture());
        assertThat(saved.getValue().getAppleId()).isEqualTo("apple-1");
        assertThat(saved.getValue().getAppleRefreshToken()).isEqualTo("refresh");
        assertThat(saved.getValue().getGoogleId()).isNull();
        assertThat(saved.getValue().getEmail()).isEqualTo("jane@example.com");
        assertThat(saved.getValue().isNoPassword()).isTrue();
        assertThat(saved.getValue().getPassword()).isEqualTo("random-hash");
        assertThat(saved.getValue().getRole()).isEqualTo("USER");
    }

    @Test
    @DisplayName("before launch, a new Google account reserves the name and isn't logged in; existing accounts can't log in")
    void beforeLaunch() {
        Instant launch = Instant.now().plusSeconds(3600);
        controller.setLaunchGate(new LaunchGate(launch.toString(), "", new AdminAccess(""), users));
        when(mongo.findById("t1", Document.class, SocialSignInController.SIGNUPS)).thenReturn(pendingFor("GOOGLE", "google-1"));
        when(users.unusablePassword()).thenReturn("random-hash");
        when(users.createUserWithEncodedPassword(any(User.class))).thenAnswer(call -> call.getArgument(0));

        assertThat(body(controller.create(Map.of("ticket", "t1", "userName", "jane"), response)))
            .containsEntry("status", "reserved").containsEntry("username", "jane").doesNotContainKey("token");
        assertThat(response.getHeader("Set-Cookie")).isNull();
        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(users).createUserWithEncodedPassword(saved.capture());
        assertThat(saved.getValue().getReservedAt()).isNotNull();

        User jane = user("u1", "jane", "jane@example.com");
        jane.setGoogleId("google-1");
        when(users.findByGoogleId("google-1")).thenReturn(Optional.of(jane));
        assertThatThrownBy(() -> controller.google(Map.of("idToken", "good"), response))
            .isInstanceOf(SaleException.class).hasMessageContaining("FeatureMe opens");
    }

    @Test
    @DisplayName("someone new with Google gets an account linked to Google")
    void newGoogleAccount() {
        when(mongo.findById("t1", Document.class, SocialSignInController.SIGNUPS)).thenReturn(pendingFor("GOOGLE", "google-1"));
        when(users.unusablePassword()).thenReturn("random-hash");
        when(users.createUserWithEncodedPassword(any(User.class))).thenAnswer(call -> call.getArgument(0));
        controller.create(Map.of("ticket", "t1", "userName", "jane"), response);
        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(users).createUserWithEncodedPassword(saved.capture());
        assertThat(saved.getValue().getGoogleId()).isEqualTo("google-1");
        assertThat(saved.getValue().getAppleId()).isNull();
        assertThat(saved.getValue().isNoPassword()).isTrue();
        assertThat(saved.getValue().isEmailConfirmed()).isTrue();
    }

    @Test
    @DisplayName("bad usernames, taken usernames and expired tickets are refused")
    void createRefused() {
        when(mongo.findById("t1", Document.class, SocialSignInController.SIGNUPS)).thenReturn(pendingFor("APPLE", "apple-1"));
        assertThatThrownBy(() -> controller.create(Map.of("ticket", "t1", "userName", "a b"), response))
            .isInstanceOf(SaleException.class);
        when(users.existsByUserName("taken")).thenReturn(true);
        assertThatThrownBy(() -> controller.create(Map.of("ticket", "t1", "userName", "taken"), response))
            .extracting(e -> ((SaleException) e).status()).isEqualTo(HttpStatus.CONFLICT);
        assertThatThrownBy(() -> controller.create(Map.of("ticket", "nope", "userName", "jane"), response))
            .extracting(e -> ((SaleException) e).status()).isEqualTo(HttpStatus.GONE);
        verify(users, never()).createUserWithEncodedPassword(any());
    }

    @Test
    @DisplayName("banned accounts can't sign in with Apple or Google either")
    void banned() {
        User jane = user("u1", "jane", "jane@example.com");
        jane.setRole("BANNED");
        when(users.findByAppleId("apple-1")).thenReturn(Optional.of(jane));
        when(users.findByGoogleId("google-1")).thenReturn(Optional.of(jane));
        assertThatThrownBy(() -> controller.apple(Map.of("identityToken", "good"), response))
            .extracting(e -> ((SaleException) e).status()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThatThrownBy(() -> controller.google(Map.of("idToken", "good"), response))
            .extracting(e -> ((SaleException) e).status()).isEqualTo(HttpStatus.FORBIDDEN);
        verify(jwt, never()).generateToken(any(), any(), any());
    }

    @Test
    @DisplayName("linking: an Apple or Google account used by another FeatureMe account is refused")
    void linkTaken() {
        loggedInAs(user("u1", "jane", "jane@example.com"));
        when(users.findByAppleId("apple-1")).thenReturn(Optional.of(user("u2", "other", "other@example.com")));
        when(users.findByGoogleId("google-1")).thenReturn(Optional.of(user("u2", "other", "other@example.com")));
        assertThatThrownBy(() -> controller.linkApple(Map.of("identityToken", "good")))
            .extracting(e -> ((SaleException) e).status()).isEqualTo(HttpStatus.CONFLICT);
        assertThatThrownBy(() -> controller.linkGoogle(Map.of("idToken", "good")))
            .extracting(e -> ((SaleException) e).status()).isEqualTo(HttpStatus.CONFLICT);
        verify(users, never()).linkApple(any(), any(), any(), any());
        verify(users, never()).linkGoogle(any(), any());
    }

    @Test
    @DisplayName("you can't remove your last way in; with Google still linked, Apple can go (and Apple is told)")
    void unlink() {
        User jane = user("u1", "jane", "jane@example.com");
        jane.setAppleId("apple-1");
        jane.setAppleRefreshToken("refresh");
        jane.setAppleClientId("com.featureme.app");
        jane.setNoPassword(true);
        loggedInAs(jane);
        assertThatThrownBy(() -> controller.unlinkApple()).isInstanceOf(SaleException.class);
        assertThat(controller.methods()).containsEntry("apple", true).containsEntry("google", false).containsEntry("password", false);

        jane.setGoogleId("google-1");
        controller.unlinkApple();
        verify(apple).revoke("refresh", "com.featureme.app");
        verify(users).unlinkApple("u1");
        // Google is now the only way in
        assertThatThrownBy(() -> controller.unlinkGoogle()).isInstanceOf(SaleException.class);

        jane.setNoPassword(false);
        assertThat(controller.unlinkGoogle()).containsEntry("google", false).containsEntry("password", true);
        verify(users).unlinkGoogle("u1");
    }

    @Test
    @DisplayName("username suggestions come from the name, or a real email, never a hidden one")
    void suggestions() {
        assertThat(SocialSignInController.suggestUserName("Jane", "Doe", null)).isEqualTo("janedoe");
        assertThat(SocialSignInController.suggestUserName(null, null, "beats.by.j@gmail.com")).isEqualTo("beats.by.j");
        assertThat(SocialSignInController.suggestUserName(null, null, "x1y2@privaterelay.appleid.com")).isEmpty();
        assertThat(SocialSignInController.suggestUserName("Zé", null, null)).isEmpty();
    }
}
