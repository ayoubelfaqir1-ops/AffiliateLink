package ma.youcode.affiliatelink.affiliate.controller;

import ma.youcode.affiliatelink.affiliate.dto.AdvertiserDashboardRow;
import ma.youcode.affiliatelink.affiliate.dto.PublisherDashboardRow;
import ma.youcode.affiliatelink.affiliate.service.DashboardService;
import ma.youcode.affiliatelink.common.enums.Role;
import ma.youcode.affiliatelink.common.exception.ResourceNotFoundException;
import ma.youcode.affiliatelink.common.security.AuthenticatedUser;
import ma.youcode.affiliatelink.offer.api.CampaignStatus;
import ma.youcode.affiliatelink.offer.api.PayoutModel;
import ma.youcode.affiliatelink.security.JwtAuthenticationFilter;
import ma.youcode.affiliatelink.security.SecurityConfig;
import ma.youcode.affiliatelink.security.service.JwtService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(DashboardController.class)
@Import({SecurityConfig.class, JwtAuthenticationFilter.class, JwtService.class})
@DisplayName("Affiliate Module: DashboardController Web Slice Tests (US6)")
class DashboardControllerTest {

    @Autowired private MockMvc mockMvc;

    @MockitoBean private DashboardService dashboardService;
    @MockitoBean private UserDetailsService userDetailsService;

    private static AuthenticatedUser publisher(long id) {
        return new AuthenticatedUser(id, "amine@pub.ma", "", Role.PUBLISHER, true);
    }

    private static AuthenticatedUser advertiser(long id) {
        return new AuthenticatedUser(id, "salma@brand.ma", "", Role.ADVERTISER, true);
    }

    @Test
    @DisplayName("S-06: PUBLISHER accesses publisher dashboard -> 200 OK")
    void publisherDashboardOk() throws Exception {
        PublisherDashboardRow row = new PublisherDashboardRow(
                100L, 7L, "Crème solaire", "code123456", true, Instant.parse("2026-12-10T10:00:00Z"),
                3, 2, 1, 2, BigDecimal.ZERO, new BigDecimal("50.00"));
        when(dashboardService.getPublisherDashboard(eq(10L), any()))
                .thenReturn(new PageImpl<>(List.of(row)));

        mockMvc.perform(get("/api/v1/dashboard/publisher").with(user(publisher(10L))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].totalClicks").value(3))
                .andExpect(jsonPath("$.content[0].validatedEarnings").value(50.00));
    }

    @Test
    @DisplayName("R-33: size=500 is capped to 100")
    void pageSizeCappedTo100() throws Exception {
        when(dashboardService.getPublisherDashboard(eq(10L), any()))
                .thenReturn(new PageImpl<>(List.of()));

        mockMvc.perform(get("/api/v1/dashboard/publisher?page=0&size=500").with(user(publisher(10L))))
                .andExpect(status().isOk());

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(dashboardService).getPublisherDashboard(eq(10L), captor.capture());
        assertThat(captor.getValue().getPageSize()).isEqualTo(100);
    }

    @Test
    @DisplayName("S-30: PUBLISHER calling advertiser dashboard -> 403 Forbidden")
    void publisherForbiddenOnAdvertiserDashboard() throws Exception {
        mockMvc.perform(get("/api/v1/dashboard/advertiser/campaigns/7").with(user(publisher(10L))))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("R-32: ADVERTISER calling publisher dashboard -> 403 Forbidden")
    void advertiserForbiddenOnPublisherDashboard() throws Exception {
        mockMvc.perform(get("/api/v1/dashboard/publisher").with(user(advertiser(20L))))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("S-07: ADVERTISER accesses advertiser dashboard -> 200 OK")
    void advertiserDashboardOk() throws Exception {
        AdvertiserDashboardRow row = new AdvertiserDashboardRow(
                7L, "Crème solaire", CampaignStatus.ACTIVE, PayoutModel.CPA_FIXED, new BigDecimal("50.00"),
                3, 2, 1, 2, BigDecimal.ZERO, new BigDecimal("50.00"),
                new BigDecimal("1000.00"), new BigDecimal("50.00"), new BigDecimal("950.00"));
        when(dashboardService.getAdvertiserDashboard(eq(20L), any()))
                .thenReturn(new PageImpl<>(List.of(row)));

        mockMvc.perform(get("/api/v1/dashboard/advertiser").with(user(advertiser(20L))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].committed").value(50.00))
                .andExpect(jsonPath("$.content[0].remaining").value(950.00));
    }

    @Test
    @DisplayName("R-32: non-owning ADVERTISER on single campaign dashboard -> 403 Forbidden")
    void nonOwnerCampaignDashboardForbidden() throws Exception {
        when(dashboardService.getAdvertiserCampaignDashboard(99L, 7L))
                .thenThrow(new AccessDeniedException("You do not own this campaign"));

        mockMvc.perform(get("/api/v1/dashboard/advertiser/campaigns/7").with(user(advertiser(99L))))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("R-32: unknown campaign id on single campaign dashboard -> 404 Not Found")
    void unknownCampaignDashboardNotFound() throws Exception {
        when(dashboardService.getAdvertiserCampaignDashboard(20L, 999999L))
                .thenThrow(new ResourceNotFoundException("Campaign not found"));

        mockMvc.perform(get("/api/v1/dashboard/advertiser/campaigns/999999").with(user(advertiser(20L))))
                .andExpect(status().isNotFound());
    }
}
