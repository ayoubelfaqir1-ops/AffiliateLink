package ma.youcode.affiliatelink.affiliate.controller;

import ma.youcode.affiliatelink.affiliate.dto.ParticipationResponse;
import ma.youcode.affiliatelink.affiliate.service.ParticipationService;
import ma.youcode.affiliatelink.common.enums.Role;
import ma.youcode.affiliatelink.common.exception.BusinessRuleException;
import ma.youcode.affiliatelink.common.exception.ResourceNotFoundException;
import ma.youcode.affiliatelink.common.security.AuthenticatedUser;
import ma.youcode.affiliatelink.security.JwtAuthenticationFilter;
import ma.youcode.affiliatelink.security.SecurityConfig;
import ma.youcode.affiliatelink.security.service.JwtService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ParticipationController.class)
@Import({SecurityConfig.class, JwtAuthenticationFilter.class, JwtService.class})
@DisplayName("Affiliate Module: ParticipationController Web Slice Tests (US1)")
class ParticipationControllerTest {

    private static final String JOIN_URL = "/api/v1/campaigns/7/participations";

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtService jwtService;

    @MockitoBean private ParticipationService participationService;
    @MockitoBean private UserDetailsService userDetailsService;

    private String bearer(Long id, String email, Role role) {
        when(userDetailsService.loadUserByUsername(email))
                .thenReturn(new AuthenticatedUser(id, email, "encoded", role, true));
        return "Bearer " + jwtService.generateAccessToken(id, email, role);
    }

    @Test
    @DisplayName("R-01: publisher joins - 201 with the affiliate link, publisher id taken from the token")
    void publisherJoins() throws Exception {
        when(participationService.join(7L, 5L)).thenReturn(new ParticipationResponse(
                100L, 7L, "aB3xK9pQ2z", "http://localhost:8081/r/aB3xK9pQ2z", true,
                Instant.parse("2026-12-09T10:00:00Z")));

        mockMvc.perform(post(JOIN_URL).header("Authorization", bearer(5L, "amine@demo.ma", Role.PUBLISHER)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(100))
                .andExpect(jsonPath("$.campaignId").value(7))
                .andExpect(jsonPath("$.code").value("aB3xK9pQ2z"))
                .andExpect(jsonPath("$.affiliateLink").value("http://localhost:8081/r/aB3xK9pQ2z"))
                .andExpect(jsonPath("$.active").value(true));

        verify(participationService).join(7L, 5L);
    }

    @Test
    @DisplayName("R-01: advertiser tries to join - 403, service never called")
    void advertiserForbidden() throws Exception {
        mockMvc.perform(post(JOIN_URL).header("Authorization", bearer(20L, "salma@demo.ma", Role.ADVERTISER)))
                .andExpect(status().isForbidden());

        verify(participationService, never()).join(anyLong(), anyLong());
    }

    @Test
    @DisplayName("R-01: no token - 401")
    void unauthenticated() throws Exception {
        mockMvc.perform(post(JOIN_URL))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(participationService);
    }

    @Test
    @DisplayName("R-03: unknown campaign - 404 ProblemDetail")
    void unknownCampaign() throws Exception {
        when(participationService.join(7L, 5L)).thenThrow(new ResourceNotFoundException("Campaign not found with id: 7"));

        mockMvc.perform(post(JOIN_URL).header("Authorization", bearer(5L, "amine@demo.ma", Role.PUBLISHER)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    @DisplayName("R-02/R-03/R-04: business rule refused - 409 ProblemDetail with the reason")
    void businessRuleRefused() throws Exception {
        when(participationService.join(7L, 5L))
                .thenThrow(new BusinessRuleException("Publisher 5 already participates in campaign 7"));

        mockMvc.perform(post(JOIN_URL).header("Authorization", bearer(5L, "amine@demo.ma", Role.PUBLISHER)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Publisher 5 already participates in campaign 7"));
    }
}
