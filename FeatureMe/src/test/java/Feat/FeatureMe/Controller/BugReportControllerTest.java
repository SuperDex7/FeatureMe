package Feat.FeatureMe.Controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import Feat.FeatureMe.Entity.User;
import Feat.FeatureMe.Service.BugReportService;
import Feat.FeatureMe.Service.CachedUserDetailsService;
import Feat.FeatureMe.Service.JwtService;
import Feat.FeatureMe.Service.RateLimitingService;
import Feat.FeatureMe.Service.SaleException;
import Feat.FeatureMe.Service.UserService;
import Feat.FeatureMe.config.SecurityConfig;

@WebMvcTest(controllers = BugReportController.class)
@Import({ SecurityConfig.class, SaleException.Handler.class })
@TestPropertySource(properties = { "resend.api.key=test-key" })
@DisplayName("Report a bug endpoint")
class BugReportControllerTest {

    @Autowired private MockMvc mockMvc;
    @MockitoBean private BugReportService bugs;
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
        User jane = new User();
        jane.setId("u1");
        jane.setUserName("jane");
        when(userService.findByUsernameOrEmail("jane@example.com")).thenReturn(Optional.of(jane));
    }

    @Test
    @DisplayName("works logged out, as plain JSON")
    void loggedOutJson() throws Exception {
        mockMvc.perform(post("/api/bug-reports").contentType(MediaType.APPLICATION_JSON)
            .content("{\"description\":\"The login button spins forever\"}")).andExpect(status().isOk());
        verify(bugs).submit(argThat(s -> s.description().startsWith("The login")), isNull(), isNull(), any(), any());
    }

    @Test
    @WithMockUser(username = "jane@example.com")
    @DisplayName("a form with a screenshot reaches the service with the picture and who sent it")
    void withScreenshot() throws Exception {
        byte[] png = { (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A };
        mockMvc.perform(multipart("/api/bug-reports")
            .file(new MockMultipartFile("screenshot", "shot.png", "image/png", png))
            .param("description", "The play button does nothing")
            .param("platform", "web")).andExpect(status().isOk());
        verify(bugs).submit(argThat(s -> "web".equals(s.platform())), eq(png),
            argThat(u -> u != null && "jane".equals(u.getUserName())), any(), any());
    }

    @Test
    @DisplayName("bots that fill in the hidden field are quietly dropped")
    void honeypot() throws Exception {
        mockMvc.perform(multipart("/api/bug-reports").param("description", "buy cheap stuff now").param("website", "spam.example"))
            .andExpect(status().isOk());
        verify(bugs, never()).submit(any(), any(), any(), any(), any());
    }
}
