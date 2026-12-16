package ma.youcode.affiliatelink.affiliate.controller;

import ma.youcode.affiliatelink.affiliate.dto.CommissionDecision;
import ma.youcode.affiliatelink.affiliate.dto.CommissionResponse;
import ma.youcode.affiliatelink.affiliate.entity.CommissionStatus;
import ma.youcode.affiliatelink.affiliate.service.CommissionService;
import ma.youcode.affiliatelink.common.enums.Role;
import ma.youcode.affiliatelink.common.exception.BusinessRuleException;
import ma.youcode.affiliatelink.common.exception.InvalidRequestException;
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
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(CommissionController.class)
@Import({SecurityConfig.class, JwtAuthenticationFilter.class, JwtService.class})
@DisplayName("Affiliate Module: CommissionController Web Slice Tests (US5)")
class CommissionControllerTest {

    @Autowired private MockMvc mockMvc;

    @MockitoBean private CommissionService commissionService;
    @MockitoBean private UserDetailsService userDetailsService;

    private static AuthenticatedUser advertiser(long id) {
        return new AuthenticatedUser(id, "salma@brand.ma", "", Role.ADVERTISER, true);
    }

    private static AuthenticatedUser publisher(long id) {
        return new AuthenticatedUser(id, "amine@pub.ma", "", Role.PUBLISHER, true);
    }

    @Test
    @DisplayName("S-05: ADVERTISER validates commission -> 200 OK")
    void advertiserValidatesReturns200() throws Exception {
        CommissionResponse response = new CommissionResponse(
                50L, 100L, 10L, 7L, null, 500L,
                new BigDecimal("50.00"), CommissionStatus.VALIDEE, null, Instant.parse("2026-12-10T12:00:00Z"));
        when(commissionService.decide(eq(20L), eq(50L), any())).thenReturn(response);

        mockMvc.perform(patch("/api/v1/commissions/50")
                        .with(user(advertiser(20L)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"decision": "VALIDER"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("VALIDEE"))
                .andExpect(jsonPath("$.amount").value(50.00));
    }

    @Test
    @DisplayName("S-28: ADVERTISER refuses commission with motif -> 200 OK")
    void advertiserRefusesReturns200() throws Exception {
        CommissionResponse response = new CommissionResponse(
                50L, 100L, 10L, 7L, null, 500L,
                new BigDecimal("50.00"), CommissionStatus.REFUSEE, "commande annulée", Instant.parse("2026-12-10T12:00:00Z"));
        when(commissionService.decide(eq(20L), eq(50L), any())).thenReturn(response);

        mockMvc.perform(patch("/api/v1/commissions/50")
                        .with(user(advertiser(20L)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"decision": "REFUSER", "motif": "commande annulée"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REFUSEE"))
                .andExpect(jsonPath("$.motif").value("commande annulée"));
    }

    @Test
    @DisplayName("R-27: missing motif on REFUSER -> 400 ProblemDetail")
    void missingMotifReturns400() throws Exception {
        when(commissionService.decide(eq(20L), eq(50L), any()))
                .thenThrow(new InvalidRequestException("motif is required when refusing a commission"));

        mockMvc.perform(patch("/api/v1/commissions/50")
                        .with(user(advertiser(20L)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"decision": "REFUSER"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    @DisplayName("R-28 / S-27: PUBLISHER is forbidden -> 403")
    void publisherForbidden() throws Exception {
        mockMvc.perform(patch("/api/v1/commissions/50")
                        .with(user(publisher(10L)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"decision": "VALIDER"}
                                """))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("R-28: non-owning ADVERTISER -> 403")
    void nonOwnerForbidden() throws Exception {
        when(commissionService.decide(eq(99L), eq(50L), any()))
                .thenThrow(new AccessDeniedException("You do not own this commission"));

        mockMvc.perform(patch("/api/v1/commissions/50")
                        .with(user(advertiser(99L)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"decision": "VALIDER"}
                                """))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("R-28: unknown commission id -> 404")
    void unknownCommissionReturns404() throws Exception {
        when(commissionService.decide(eq(20L), eq(999999L), any()))
                .thenThrow(new ResourceNotFoundException("Commission not found"));

        mockMvc.perform(patch("/api/v1/commissions/999999")
                        .with(user(advertiser(20L)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"decision": "VALIDER"}
                                """))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    @DisplayName("R-26 / S-29: already decided commission -> 409 ProblemDetail")
    void alreadyDecidedReturns409() throws Exception {
        when(commissionService.decide(eq(20L), eq(50L), any()))
                .thenThrow(new BusinessRuleException("Commission has already been decided"));

        mockMvc.perform(patch("/api/v1/commissions/50")
                        .with(user(advertiser(20L)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"decision": "VALIDER"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    @DisplayName("R-26: concurrent @Version conflict -> 409 ProblemDetail")
    void optimisticLockConflictReturns409() throws Exception {
        when(commissionService.decide(eq(20L), eq(50L), any()))
                .thenThrow(new OptimisticLockingFailureException("stale version"));

        mockMvc.perform(patch("/api/v1/commissions/50")
                        .with(user(advertiser(20L)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"decision": "VALIDER"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    @DisplayName("Unauthenticated request -> 401")
    void unauthenticatedReturns401() throws Exception {
        mockMvc.perform(patch("/api/v1/commissions/50")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"decision": "VALIDER"}
                                """))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("R-30 / R-33: PUBLISHER lists own commissions with status filter -> 200 OK")
    void publisherListsOwnCommissions() throws Exception {
        CommissionResponse item = new CommissionResponse(
                50L, 100L, 10L, 7L, null, 500L,
                new BigDecimal("50.00"), CommissionStatus.REFUSEE, "commande annulée", Instant.parse("2026-12-10T12:00:00Z"));
        when(commissionService.listCommissions(any(), eq(CommissionStatus.REFUSEE), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(item)));

        mockMvc.perform(get("/api/v1/commissions?status=REFUSEE").with(user(publisher(10L))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].status").value("REFUSEE"))
                .andExpect(jsonPath("$.content[0].motif").value("commande annulée"));
    }
}
