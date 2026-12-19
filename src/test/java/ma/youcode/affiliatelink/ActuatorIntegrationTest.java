package ma.youcode.affiliatelink;

import ma.youcode.affiliatelink.common.enums.Niche;
import ma.youcode.affiliatelink.security.dto.LoginRequest;
import ma.youcode.affiliatelink.security.dto.RegisterPublisherRequest;
import ma.youcode.affiliatelink.security.service.AuthService;
import ma.youcode.affiliatelink.support.AbstractPostgresContainerTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.info.BuildProperties;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@DisplayName("US3: Actuator Health, Probes, Info & Security Integration Tests")
class ActuatorIntegrationTest extends AbstractPostgresContainerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthService authService;

    @Autowired
    private ObjectProvider<BuildProperties> buildProperties;

    private String adminToken() {
        return authService.login(new LoginRequest("admin@affiliatelink.local", "Admin123!")).accessToken();
    }

    private String publisherToken() {
        String email = "pub-actuator-" + UUID.randomUUID() + "@example.com";
        authService.registerPublisher(new RegisterPublisherRequest(
                email, "Password123!", "Sara", "Benali", Niche.TECH, "Tech creator", "Morocco"
        ));
        return authService.login(new LoginRequest(email, "Password123!")).accessToken();
    }

    @Test
    @DisplayName("Public probes (/health, /liveness, /readiness) respond 200 without token and hide details")
    void publicProbesRespondWithoutToken() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components").doesNotExist());

        mockMvc.perform(get("/actuator/health/liveness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        mockMvc.perform(get("/actuator/health/readiness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    @DisplayName("Protected actuator endpoints return 401 without token and 403 for non-ADMIN")
    void protectedActuatorEndpointsRequireAdmin() throws Exception {
        mockMvc.perform(get("/actuator/metrics"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/actuator/info"))
                .andExpect(status().isUnauthorized());

        String pubToken = publisherToken();

        mockMvc.perform(get("/actuator/metrics")
                        .header("Authorization", "Bearer " + pubToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/actuator/info")
                        .header("Authorization", "Bearer " + pubToken))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("ADMIN can access /actuator/health details, /actuator/metrics, and /actuator/info")
    void adminCanAccessActuatorDetailsMetricsAndInfo() throws Exception {
        String token = adminToken();

        mockMvc.perform(get("/actuator/health")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components.db.status").value("UP"));

        mockMvc.perform(get("/actuator/metrics")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.names").isArray())
                .andExpect(jsonPath("$.names", org.hamcrest.Matchers.hasItems(
                        "affiliate.clics",
                        "affiliate.postbacks",
                        "affiliate.postbacks.limites",
                        "affiliate.commissions",
                        "affiliate.commissions.decisions",
                        "affiliate.campagnes.pauses"
                )));

        mockMvc.perform(get("/actuator/metrics/affiliate.postbacks")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("affiliate.postbacks"));

        var infoResult = mockMvc.perform(get("/actuator/info")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.app.name").value("AffiliateLink API"))
                .andExpect(jsonPath("$.app.description").isNotEmpty())
                .andExpect(jsonPath("$.app.version").isNotEmpty())
                .andExpect(jsonPath("$.app.contact").value("admin@affiliatelink.local"))
                .andExpect(jsonPath("$.app.developer").value("Ayoub El Faqir"));

        if (buildProperties.getIfAvailable() != null) {
            infoResult.andExpect(jsonPath("$.build.version").value("0.0.1-SNAPSHOT"));
        }
    }
}
