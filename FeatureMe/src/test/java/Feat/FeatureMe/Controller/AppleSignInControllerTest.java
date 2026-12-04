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
import Feat.FeatureMe.Service.JwtService;
import Feat.FeatureMe.Service.SaleException;
import Feat.FeatureMe.Service.UserService;

@DisplayName("Sign in with Apple: accounts")
class AppleSignInControllerTest {

    private AppleSignInService apple;
    private UserService users;
    private JwtService jwt;
    private MongoTemplate mongo;
    private AppleSignInController controller;
    private MockHttpServletResponse response;

    private static final AppleSignInService.Identity JANE =
        new AppleSignInService.Identity("apple-1", "jane@example.com", true, false, "com.featureme.app");

    @BeforeEach
    void setUp() {
        apple = mock(AppleSignInService.class);
        users = mock(UserService.class);
        jwt = mock(JwtService.class);
        mongo = mock(MongoTemplate.class);
        controller = new AppleSignInController(apple, users, jwt, mongo);
        response = new MockHttpServletResponse();
        when(apple.verify("good")).thenReturn(JANE);
        when(jwt.generateToken(anyString(), any(), anyString())).thenReturn("jwt");
        when(users.findByAppleId(anyString())).thenReturn(Optional.empty());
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

    @Test
    @DisplayName("an account linked to that Apple ID is logged in, with the same token and cookie as a password login")
    void linkedLogsIn() {
        when(users.findByAppleId("apple-1")).thenReturn(Optional.of(user("u1", "jane", "jane@example.com")));
        Map<String, Object> result = body(controller.signIn(Map.of("identityToken", "good"), response));
        assertThat(result).containsEntry("status", "logged-in").containsEntry("token", "jwt").containsEntry("username", "jane");
        assertThat(response.getHeader("Set-Cookie")).contains("sessionToken=jwt");
    }

    @Test
    @DisplayName("an existing account with the same email gets Apple linked, then logs in")
    void sameEmailLinks() {
        User jane = user("u1", "jane", "jane@example.com");
        when(users.findByUsernameOrEmail("jane@example.com")).thenReturn(Optional.of(jane));
        when(apple.refreshToken("code", "com.featureme.app")).thenReturn("refresh");
        Map<String, Object> result = body(controller.signIn(Map.of("identityToken", "good", "authorizationCode", "code"), response));
        assertThat(result).containsEntry("status", "logged-in");
        verify(users).linkApple("u1", "apple-1", "refresh", "com.featureme.app");
    }

    @Test
    @DisplayName("an email Apple hasn't verified is never used to log into someone's account")
    void unverifiedEmailNotLinked() {
        when(apple.verify("unverified")).thenReturn(new AppleSignInService.Identity("apple-2", "jane@example.com", false, false, "com.featureme.app"));
        when(users.findByUsernameOrEmail("jane@example.com")).thenReturn(Optional.of(user("u1", "jane", "jane@example.com")));
        Map<String, Object> result = body(controller.signIn(Map.of("identityToken", "unverified"), response));
        assertThat(result).containsEntry("status", "choose-username");
        verify(users, never()).linkApple(any(), any(), any(), any());
        assertThat(response.getHeader("Set-Cookie")).isNull();
    }

    @Test
    @DisplayName("someone new picks a username, then the account is made without a password and logged in")
    void newAccount() {
        Map<String, Object> first = body(controller.signIn(
            Map.of("identityToken", "good", "firstName", "Jane", "lastName", "Doe"), response));
        assertThat(first).containsEntry("status", "choose-username").containsEntry("suggestedUserName", "janedoe");
        ArgumentCaptor<Document> pending = ArgumentCaptor.forClass(Document.class);
        verify(mongo).insert(pending.capture(), eq(AppleSignInController.SIGNUPS));
        String ticket = (String) first.get("ticket");
        assertThat(pending.getValue().getString("_id")).isEqualTo(ticket);

        when(mongo.findById(ticket, Document.class, AppleSignInController.SIGNUPS)).thenReturn(pending.getValue());
        when(users.unusablePassword()).thenReturn("random-hash");
        when(users.createUserWithEncodedPassword(any(User.class))).thenAnswer(call -> call.getArgument(0));
        Map<String, Object> made = body(controller.create(Map.of("ticket", ticket, "userName", "jane.doe"), response));
        assertThat(made).containsEntry("status", "logged-in").containsEntry("username", "jane.doe");

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(users).createUserWithEncodedPassword(saved.capture());
        assertThat(saved.getValue().getAppleId()).isEqualTo("apple-1");
        assertThat(saved.getValue().getEmail()).isEqualTo("jane@example.com");
        assertThat(saved.getValue().isNoPassword()).isTrue();
        assertThat(saved.getValue().getPassword()).isEqualTo("random-hash");
        assertThat(saved.getValue().getRole()).isEqualTo("USER");
    }

    @Test
    @DisplayName("bad usernames, taken usernames and expired tickets are refused")
    void createRefused() {
        Document pending = new Document("_id", "t1").append("appleId", "apple-1").append("email", "jane@example.com")
            .append("expireAt", Date.from(Instant.now().plusSeconds(600)));
        when(mongo.findById("t1", Document.class, AppleSignInController.SIGNUPS)).thenReturn(pending);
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
    @DisplayName("banned accounts can't sign in with Apple either")
    void banned() {
        User jane = user("u1", "jane", "jane@example.com");
        jane.setRole("BANNED");
        when(users.findByAppleId("apple-1")).thenReturn(Optional.of(jane));
        assertThatThrownBy(() -> controller.signIn(Map.of("identityToken", "good"), response))
            .extracting(e -> ((SaleException) e).status()).isEqualTo(HttpStatus.FORBIDDEN);
        verify(jwt, never()).generateToken(any(), any(), any());
    }

    @Test
    @DisplayName("linking: an Apple ID used by another account is refused")
    void linkTaken() {
        loggedInAs(user("u1", "jane", "jane@example.com"));
        when(users.findByAppleId("apple-1")).thenReturn(Optional.of(user("u2", "other", "other@example.com")));
        assertThatThrownBy(() -> controller.link(Map.of("identityToken", "good")))
            .extracting(e -> ((SaleException) e).status()).isEqualTo(HttpStatus.CONFLICT);
        verify(users, never()).linkApple(any(), any(), any(), any());
    }

    @Test
    @DisplayName("unlinking needs a password first, so nobody locks themselves out; then Apple is told")
    void unlink() {
        User jane = user("u1", "jane", "jane@example.com");
        jane.setAppleId("apple-1");
        jane.setAppleRefreshToken("refresh");
        jane.setAppleClientId("com.featureme.app");
        jane.setNoPassword(true);
        loggedInAs(jane);
        assertThatThrownBy(() -> controller.unlink()).isInstanceOf(SaleException.class);
        assertThat(controller.methods()).containsEntry("apple", true).containsEntry("password", false);

        jane.setNoPassword(false);
        controller.unlink();
        verify(apple).revoke("refresh", "com.featureme.app");
        verify(users).unlinkApple("u1");
    }

    @Test
    @DisplayName("username suggestions come from the name, or a real email, never a hidden one")
    void suggestions() {
        assertThat(AppleSignInController.suggestUserName("Jane", "Doe", null)).isEqualTo("janedoe");
        assertThat(AppleSignInController.suggestUserName(null, null, "beats.by.j@gmail.com")).isEqualTo("beats.by.j");
        assertThat(AppleSignInController.suggestUserName(null, null, "x1y2@privaterelay.appleid.com")).isEmpty();
        assertThat(AppleSignInController.suggestUserName("Zé", null, null)).isEmpty();
    }
}
