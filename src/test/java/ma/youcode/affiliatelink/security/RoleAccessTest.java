package ma.youcode.affiliatelink.security;

import ma.youcode.affiliatelink.common.enums.Niche;
import ma.youcode.affiliatelink.common.enums.Role;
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
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
        UserDetails user = User.withUsername(email)
                .password("encoded")
                .roles(role.name())
                .build();
        when(userDetailsService.loadUserByUsername(email)).thenReturn(user);
        return jwtService.generateAccessToken(1L, email, role);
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
    @DisplayName("POST /api/offres as ADVERTISER - Should return 201 Created")
    void shouldAllowAdvertiserToCreateOffre() throws Exception {
        String token = tokenFor("adv@example.com", Role.ADVERTISER);
        when(offreService.create(any())).thenReturn(new OffreResponse(
                10L, 1L, "Summer Tech Deal", "Promo offer",
                "https://example.com/deal", Niche.TECH, LocalDateTime.now(), Set.of("tech"), List.of()
        ));

        mockMvc.perform(post("/api/offres")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_OFFRE_JSON))
                .andExpect(status().isCreated());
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
}
