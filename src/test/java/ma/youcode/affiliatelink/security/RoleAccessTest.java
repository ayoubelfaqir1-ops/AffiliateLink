package ma.youcode.affiliatelink.security;

import ma.youcode.affiliatelink.common.enums.Niche;
import ma.youcode.affiliatelink.common.enums.Role;
import ma.youcode.affiliatelink.common.security.AuthenticatedUser;
import ma.youcode.affiliatelink.offer.controller.OffreController;
import ma.youcode.affiliatelink.offer.dto.OffreResponse;
import ma.youcode.affiliatelink.offer.service.OffreService;
import ma.youcode.affiliatelink.profile.controller.ProfileController;
import ma.youcode.affiliatelink.profile.service.ProfileAdminService;
import ma.youcode.affiliatelink.security.service.JwtService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({OffreController.class, ProfileController.class})
@Import({SecurityConfig.class, JwtAuthenticationFilter.class, JwtService.class})
@DisplayName("Security Module: US6 Role-Based Access Control Tests")
class RoleAccessTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private OffreService offreService;

    @MockitoBean
    private ProfileAdminService profileAdminService;

    @MockitoBean
    private UserDetailsService userDetailsService;

    private static final String VALID_OFFRE_JSON = """
            {
              "advertiserId": 1,
              "title": "Summer Tech Deal",
              "description": "Promo offer",
              "landingUrl": "https://example.com/deal",
              "niche": "TECH",
              "tags": ["tech"]
            }
            """;

    private static final String SUSPEND_PROFILE_JSON = """
            {
              "status": "SUSPENDED"
            }
            """;

    private String tokenFor(String email, Role role) {
        return tokenFor(1L, email, role);
    }

    private String tokenFor(Long id, String email, Role role) {
        UserDetails user = new AuthenticatedUser(id, email, "encoded", role, true);
        when(userDetailsService.loadUserByUsername(email)).thenReturn(user);
        return jwtService.generateAccessToken(id, email, role);
    }

    @Test
    @DisplayName("POST /api/offres without authentication - Should return 401 (not 403)")
    void shouldReturn401WhenCreatingOffreUnauthenticated() throws Exception {
        mockMvc.perform(post("/api/offres")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_OFFRE_JSON))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("POST /api/offres as PUBLISHER - Should return 403 Forbidden")
    void shouldReturn403WhenPublisherCreatesOffre() throws Exception {
        String token = tokenFor("pub@example.com", Role.PUBLISHER);

        mockMvc.perform(post("/api/offres")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_OFFRE_JSON))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("POST /api/offres as ADVERTISER - Should return 201 Created using token advertiserId")
    void shouldAllowAdvertiserToCreateOffre() throws Exception {
        String token = tokenFor(42L, "adv@example.com", Role.ADVERTISER);
        when(offreService.create(any(), eq(42L))).thenReturn(new OffreResponse(
                10L, 42L, "Summer Tech Deal", "Promo offer",
                "https://example.com/deal", Niche.TECH, LocalDateTime.now(), Set.of("tech"), List.of()
        ));

        mockMvc.perform(post("/api/offres")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_OFFRE_JSON))
                .andExpect(status().isCreated());

        verify(offreService).create(any(), eq(42L));
    }

    @Test
    @DisplayName("PUT /api/offres/10 as another ADVERTISER - Should return 403 Forbidden")
    void shouldReturn403WhenOtherAdvertiserUpdatesOffre() throws Exception {
        String token = tokenFor(99L, "other@example.com", Role.ADVERTISER);
        when(offreService.updateOffre(eq(10L), any(), eq(99L)))
                .thenThrow(new AccessDeniedException("You do not own this offer"));

        mockMvc.perform(put("/api/offres/10")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_OFFRE_JSON))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("DELETE /api/offres/10 as another ADVERTISER - Should return 403 Forbidden")
    void shouldReturn403WhenOtherAdvertiserDeletesOffre() throws Exception {
        String token = tokenFor(99L, "other@example.com", Role.ADVERTISER);
        doThrow(new AccessDeniedException("You do not own this offer"))
                .when(offreService).deleteOffre(10L, 99L);

        mockMvc.perform(delete("/api/offres/10")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("PATCH /api/admin/profiles/1/status without authentication - Should return 401 (not 403)")
    void shouldReturn401WhenSuspendingProfileUnauthenticated() throws Exception {
        mockMvc.perform(patch("/api/admin/profiles/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(SUSPEND_PROFILE_JSON))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("PATCH /api/admin/profiles/1/status as ADVERTISER - Should return 403 Forbidden")
    void shouldReturn403WhenAdvertiserSuspendsProfile() throws Exception {
        String token = tokenFor("adv@example.com", Role.ADVERTISER);

        mockMvc.perform(patch("/api/admin/profiles/1/status")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(SUSPEND_PROFILE_JSON))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("PATCH /api/admin/profiles/1/status as PUBLISHER - Should return 403 Forbidden")
    void shouldReturn403WhenPublisherSuspendsProfile() throws Exception {
        String token = tokenFor("pub@example.com", Role.PUBLISHER);

        mockMvc.perform(patch("/api/admin/profiles/1/status")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(SUSPEND_PROFILE_JSON))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("PATCH /api/admin/profiles/1/status as ADMIN - Should return 204 No Content")
    void shouldAllowAdminToSuspendProfile() throws Exception {
        String token = tokenFor("admin@example.com", Role.ADMIN);

        mockMvc.perform(patch("/api/admin/profiles/1/status")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(SUSPEND_PROFILE_JSON))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("GET /actuator/metrics without authentication - Should return 401")
    void shouldReturn401OnActuatorMetricsUnauthenticated() throws Exception {
        mockMvc.perform(get("/actuator/metrics"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("GET /actuator/metrics as PUBLISHER - Should return 403 Forbidden")
    void shouldReturn403OnActuatorMetricsAsPublisher() throws Exception {
        String token = tokenFor("pub@example.com", Role.PUBLISHER);

        mockMvc.perform(get("/actuator/metrics")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("GET /actuator/info as ADVERTISER - Should return 403 Forbidden")
    void shouldReturn403OnActuatorInfoAsAdvertiser() throws Exception {
        String token = tokenFor("adv@example.com", Role.ADVERTISER);

        mockMvc.perform(get("/actuator/info")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }
}
