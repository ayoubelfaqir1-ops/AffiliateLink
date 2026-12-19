package ma.youcode.affiliatelink.affiliate.service;

import ma.youcode.affiliatelink.affiliate.dto.CommissionDecision;
import ma.youcode.affiliatelink.affiliate.dto.CommissionDecisionRequest;
import ma.youcode.affiliatelink.affiliate.dto.CommissionResponse;
import ma.youcode.affiliatelink.affiliate.entity.Commission;
import ma.youcode.affiliatelink.affiliate.entity.CommissionStatus;
import ma.youcode.affiliatelink.affiliate.repository.CommissionRepository;
import ma.youcode.affiliatelink.common.exception.BusinessRuleException;
import ma.youcode.affiliatelink.common.exception.InvalidRequestException;
import ma.youcode.affiliatelink.common.exception.ResourceNotFoundException;
import ma.youcode.affiliatelink.common.metrics.AffiliateMetrics;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("Affiliate Module: CommissionService Unit Tests (US5)")
class CommissionServiceTest {

    private static final Long ADVERTISER_ID = 20L;
    private static final Long OTHER_ADVERTISER_ID = 99L;
    private static final Long COMMISSION_ID = 50L;
    private static final Long CAMPAIGN_ID = 7L;

    @Mock
    private CommissionRepository commissionRepository;

    @Mock
    private BudgetService budgetService;

    @Mock
    private AffiliateMetrics metrics;

    @InjectMocks
    private CommissionService commissionService;

    private static Commission pendingCommission() {
        Commission c = Commission.forConversion(
                100L, 10L, CAMPAIGN_ID, ADVERTISER_ID, 500L,
                new BigDecimal("50.00"), Instant.parse("2026-12-10T12:00:00Z")
        );
        ReflectionTestUtils.setField(c, "id", COMMISSION_ID);
        return c;
    }

    @Test
    @DisplayName("R-26 / S-05: VALIDER transitions EN_ATTENTE -> VALIDEE without releasing budget")
    void validateTransitionsToValidee() {
        Commission commission = pendingCommission();
        when(commissionRepository.findById(COMMISSION_ID)).thenReturn(Optional.of(commission));
        when(commissionRepository.save(commission)).thenReturn(commission);

        CommissionResponse response = commissionService.decide(
                ADVERTISER_ID, COMMISSION_ID, new CommissionDecisionRequest(CommissionDecision.VALIDER, null));

        assertThat(response.status()).isEqualTo(CommissionStatus.VALIDEE);
        assertThat(response.motif()).isNull();
        verifyNoInteractions(budgetService);
        verify(metrics).recordCommissionDecision(AffiliateMetrics.CommissionDecision.VALIDEE);
    }

    @Test
    @DisplayName("R-29 / S-28: REFUSER transitions EN_ATTENTE -> REFUSEE with motif and releases budget")
    void refuseTransitionsToRefuseeAndReleasesBudget() {
        Commission commission = pendingCommission();
        when(commissionRepository.findById(COMMISSION_ID)).thenReturn(Optional.of(commission));
        when(commissionRepository.save(commission)).thenReturn(commission);

        CommissionResponse response = commissionService.decide(
                ADVERTISER_ID, COMMISSION_ID, new CommissionDecisionRequest(CommissionDecision.REFUSER, "  commande annulée  "));

        assertThat(response.status()).isEqualTo(CommissionStatus.REFUSEE);
        assertThat(response.motif()).isEqualTo("commande annulée");
        verify(budgetService).release(CAMPAIGN_ID, new BigDecimal("50.00"));
        verify(metrics).recordCommissionDecision(AffiliateMetrics.CommissionDecision.REFUSEE);
    }

    @Test
    @DisplayName("R-27: REFUSER without or with blank motif throws 400 InvalidRequestException")
    void refuseWithoutMotifRejected() {
        Commission commission = pendingCommission();
        when(commissionRepository.findById(COMMISSION_ID)).thenReturn(Optional.of(commission));

        assertThatThrownBy(() -> commissionService.decide(
                ADVERTISER_ID, COMMISSION_ID, new CommissionDecisionRequest(CommissionDecision.REFUSER, "   ")))
                .isInstanceOf(InvalidRequestException.class);
        verifyNoInteractions(budgetService);
        verify(commissionRepository, never()).save(any());
    }

    @Test
    @DisplayName("R-28: unknown commission id throws 404 ResourceNotFoundException")
    void unknownCommissionThrows404() {
        when(commissionRepository.findById(999999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> commissionService.decide(
                ADVERTISER_ID, 999999L, new CommissionDecisionRequest(CommissionDecision.VALIDER, null)))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("R-28 / S-27: other advertiser throws 403 AccessDeniedException")
    void otherAdvertiserThrows403() {
        when(commissionRepository.findById(COMMISSION_ID)).thenReturn(Optional.of(pendingCommission()));

        assertThatThrownBy(() -> commissionService.decide(
                OTHER_ADVERTISER_ID, COMMISSION_ID, new CommissionDecisionRequest(CommissionDecision.VALIDER, null)))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(budgetService);
    }

    @Test
    @DisplayName("R-26 / S-29: already decided commission throws 409 BusinessRuleException")
    void alreadyDecidedThrows409() {
        Commission commission = pendingCommission();
        commission.refuse("commande annulée");
        when(commissionRepository.findById(COMMISSION_ID)).thenReturn(Optional.of(commission));

        assertThatThrownBy(() -> commissionService.decide(
                ADVERTISER_ID, COMMISSION_ID, new CommissionDecisionRequest(CommissionDecision.VALIDER, null)))
                .isInstanceOf(BusinessRuleException.class);
        verifyNoInteractions(budgetService);
        verify(commissionRepository, never()).save(any());
    }
}
