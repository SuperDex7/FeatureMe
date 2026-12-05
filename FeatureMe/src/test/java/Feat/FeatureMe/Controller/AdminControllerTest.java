package Feat.FeatureMe.Controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import Feat.FeatureMe.Entity.User;
import Feat.FeatureMe.Service.AdminAccess;
import Feat.FeatureMe.Service.AdminService;
import Feat.FeatureMe.Service.CachedUserDetailsService;
import Feat.FeatureMe.Service.JwtService;
import Feat.FeatureMe.Service.RateLimitingService;
import Feat.FeatureMe.Service.SaleException;
import Feat.FeatureMe.Service.UserService;
import Feat.FeatureMe.config.SecurityConfig;

@WebMvcTest(controllers = AdminController.class)
@Import({ SecurityConfig.class, SaleException.Handler.class, AdminAccess.class })
@TestPropertySource(properties = { "resend.api.key=test-key", "admin.user-ids=boss-id, other-admin" })
@DisplayName("Admin endpoints")
class AdminControllerTest {

    @Autowired private MockMvc mockMvc;
    @MockitoBean private AdminService admin;
    @MockitoBean private Feat.FeatureMe.Service.ModerationService moderation;
    @MockitoBean private Feat.FeatureMe.Service.ContentReportService contentReports;
    @MockitoBean private Feat.FeatureMe.Service.BugReportService bugReports;
    @MockitoBean private UserService userService;
    @MockitoBean private JwtService jwtService;
    @MockitoBean private CachedUserDetailsService cachedUserDetailsService;
    @MockitoBean private RateLimitingService rateLimitingService;
    @MockitoBean private Feat.FeatureMe.Service.ModerationGate gate;

    @BeforeEach
    void setUp() {
        when(rateLimitingService.isWithinRateLimit(anyString(), anyString())).thenReturn(true);
        when(rateLimitingService.getRateLimitInfo(anyString(), any()))
            .thenReturn(new RateLimitingService.RateLimitInfo(0, 100, 60));
        when(userService.findByUsernameOrEmail("boss@example.com")).thenReturn(Optional.of(user("boss-id", "boss")));
        when(userService.findByUsernameOrEmail("fan@example.com")).thenReturn(Optional.of(user("fan-id", "fan")));
    }

    private static User user(String id, String name) {
        User u = new User();
        u.setId(id);
        u.setUserName(name);
        return u;
    }

    @Test
    @WithMockUser(username = "fan@example.com")
    @DisplayName("everyone else gets 'not found', and nothing is read or changed")
    void othersGetNotFound() throws Exception {
        mockMvc.perform(get("/api/admin/reports")).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/admin/money")).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/admin/bug-reports")).andExpect(status().isNotFound());
        verify(bugReports, never()).list(any(Boolean.class), any(Integer.class), any(Integer.class));
        mockMvc.perform(post("/api/admin/reports/r1/close").contentType(MediaType.APPLICATION_JSON)
            .content("{\"outcome\":\"DISMISSED\"}")).andExpect(status().isNotFound());
        verify(admin, never()).reports(any(Boolean.class), any(Integer.class), any(Integer.class));
        verify(admin, never()).money(any());
        verify(admin, never()).closeReport(any(), any(), any(), any());
    }

    @Test
    @DisplayName("logged out: no access")
    void loggedOut() throws Exception {
        mockMvc.perform(get("/api/admin/reports")).andExpect(status().is4xxClientError());
        verify(admin, never()).reports(any(Boolean.class), any(Integer.class), any(Integer.class));
    }

    @Test
    @WithMockUser(username = "boss@example.com")
    @DisplayName("an admin sees reports and can close one")
    void adminWorks() throws Exception {
        when(admin.reports(true, 0, 20)).thenReturn(List.of());
        when(admin.openReportCount()).thenReturn(2L);
        mockMvc.perform(get("/api/admin/reports")).andExpect(status().isOk()).andExpect(jsonPath("$.openCount").value(2));

        mockMvc.perform(post("/api/admin/reports/r1/close").contentType(MediaType.APPLICATION_JSON)
            .content("{\"outcome\":\"RESOLVED\",\"note\":\"Refunded\"}")).andExpect(status().isOk());
        verify(admin).closeReport(eq("r1"), eq("RESOLVED"), eq("Refunded"), any(User.class));
    }

    @Test
    @WithMockUser(username = "fan@example.com")
    @DisplayName("the security chain blocks banned accounts before any controller runs")
    void bannedBlockedInChain() throws Exception {
        when(gate.restrictionFor(eq("fan@example.com"), any()))
            .thenReturn(new Feat.FeatureMe.Service.ModerationGate.Restriction(true, null));
        mockMvc.perform(get("/api/admin/reports")).andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("BANNED"));
    }
}
