package ma.youcode.affiliatelink.affiliate.service;

import ma.youcode.affiliatelink.affiliate.entity.CampaignBudget;
import ma.youcode.affiliatelink.affiliate.repository.CampaignBudgetRepository;
import ma.youcode.affiliatelink.offer.api.BudgetEpuise;
import ma.youcode.affiliatelink.offer.api.CampaignDto;
import ma.youcode.affiliatelink.offer.api.CampaignStatus;
import ma.youcode.affiliatelink.offer.api.PayoutModel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("Affiliate Module: BudgetService Unit Tests (US4)")
class BudgetServiceTest {

    private static final Long CAMPAIGN_ID = 7L;

    @Mock
    private CampaignBudgetRepository campaignBudgetRepository;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @InjectMocks
    private BudgetService budgetService;

    private static CampaignDto campaign(PayoutModel model, String budget, String payoutValue) {
        return new CampaignDto(
                CAMPAIGN_ID, 1L, 20L, "https://brand.example.com/p", "Campaign",
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31),
                new BigDecimal(budget), model, new BigDecimal(payoutValue), CampaignStatus.ACTIVE
        );
    }

    @Test
    @DisplayName("R-21: fixed models use payoutValue with scale 2")
    void calculateCommissionAmountFixedModels() {
        assertThat(budgetService.calculateCommissionAmount(
                campaign(PayoutModel.CPC, "1000", "400"), null))
                .isEqualByComparingTo("400.00");
        assertThat(budgetService.calculateCommissionAmount(
                campaign(PayoutModel.CPL, "1000", "20.5"), null))
                .isEqualByComparingTo("20.50");
        assertThat(budgetService.calculateCommissionAmount(
                campaign(PayoutModel.CPA_FIXED, "1000", "50"), null))
                .isEqualByComparingTo("50.00");
    }

    @Test
    @DisplayName("R-21: CPA_PERCENT computes amount * payoutValue / 100 with scale 2 HALF_UP")
    void calculateCommissionAmountCpaPercentHalfUp() {
        CampaignDto percentCampaign = campaign(PayoutModel.CPA_PERCENT, "1000", "12.50");

        // 199.99 * 12.50 / 100 = 24.99875 -> 25.00
        assertThat(budgetService.calculateCommissionAmount(percentCampaign, new BigDecimal("199.99")))
                .isEqualByComparingTo("25.00");

        // 10.04 * 12.50 / 100 = 1.255 -> 1.26 (HALF_UP)
        assertThat(budgetService.calculateCommissionAmount(percentCampaign, new BigDecimal("10.04")))
                .isEqualByComparingTo("1.26");
    }

    @Test
    @DisplayName("R-23: tryReserve reserves amount when remaining budget is sufficient")
    void tryReserveSucceedsWhenBudgetSufficient() {
        CampaignDto dto = campaign(PayoutModel.CPA_FIXED, "1000.00", "50.00");
        CampaignBudget ledger = new CampaignBudget(CAMPAIGN_ID, new BigDecimal("1000.00"));
        when(campaignBudgetRepository.findByCampaignIdForUpdate(CAMPAIGN_ID)).thenReturn(Optional.of(ledger));

        boolean reserved = budgetService.tryReserve(dto, new BigDecimal("50.00"));

        assertThat(reserved).isTrue();
        assertThat(ledger.getCommitted()).isEqualByComparingTo("50.00");
        assertThat(ledger.remaining()).isEqualByComparingTo("950.00");
        assertThat(ledger.isExhausted()).isFalse();
        verify(campaignBudgetRepository).insertIfAbsent(CAMPAIGN_ID, new BigDecimal("1000.00"));
        verify(campaignBudgetRepository).save(ledger);
        verify(eventPublisher, never()).publishEvent(any());
    }

    @Test
    @DisplayName("R-24: tryReserve returns false without saving when committed + amount exceeds totalBudget")
    void tryReserveFailsWhenBudgetInsufficient() {
        CampaignDto dto = campaign(PayoutModel.CPC, "1000.00", "400.00");
        CampaignBudget ledger = new CampaignBudget(CAMPAIGN_ID, new BigDecimal("1000.00"));
        ledger.addCommitted(new BigDecimal("800.00"));
        when(campaignBudgetRepository.findByCampaignIdForUpdate(CAMPAIGN_ID)).thenReturn(Optional.of(ledger));

        boolean reserved = budgetService.tryReserve(dto, new BigDecimal("400.00"));

        assertThat(reserved).isFalse();
        assertThat(ledger.getCommitted()).isEqualByComparingTo("800.00");
        verify(campaignBudgetRepository, never()).save(any());
        verify(eventPublisher, never()).publishEvent(any());
    }

    @Test
    @DisplayName("R-25: fixed model publishes BudgetEpuise once when remaining < payoutValue")
    void tryReservePublishesBudgetEpuiseOnceWhenRemainingBelowPayoutValue() {
        CampaignDto dto = campaign(PayoutModel.CPC, "1000.00", "400.00");
        CampaignBudget ledger = new CampaignBudget(CAMPAIGN_ID, new BigDecimal("1000.00"));
        ledger.addCommitted(new BigDecimal("400.00")); // 600 remaining -> after 400, 200 < 400
        when(campaignBudgetRepository.findByCampaignIdForUpdate(CAMPAIGN_ID)).thenReturn(Optional.of(ledger));

        boolean reserved = budgetService.tryReserve(dto, new BigDecimal("400.00"));

        assertThat(reserved).isTrue();
        assertThat(ledger.isExhausted()).isTrue();
        assertThat(ledger.remaining()).isEqualByComparingTo("200.00");
        verify(eventPublisher, times(1)).publishEvent(new BudgetEpuise(CAMPAIGN_ID));
    }

    @Test
    @DisplayName("R-25: CPA_PERCENT publishes BudgetEpuise only when remaining reaches 0")
    void tryReserveCpaPercentPublishesOnlyAtZeroRemaining() {
        CampaignDto dto = campaign(PayoutModel.CPA_PERCENT, "100.00", "10.00");
        CampaignBudget ledger = new CampaignBudget(CAMPAIGN_ID, new BigDecimal("100.00"));
        ledger.addCommitted(new BigDecimal("95.00"));
        when(campaignBudgetRepository.findByCampaignIdForUpdate(CAMPAIGN_ID)).thenReturn(Optional.of(ledger));

        // 2.00 reserved -> 3.00 remaining (not 0 yet)
        assertThat(budgetService.tryReserve(dto, new BigDecimal("2.00"))).isTrue();
        assertThat(ledger.isExhausted()).isFalse();
        verify(eventPublisher, never()).publishEvent(any());

        // 3.00 reserved -> 0.00 remaining -> exhausted
        assertThat(budgetService.tryReserve(dto, new BigDecimal("3.00"))).isTrue();
        assertThat(ledger.isExhausted()).isTrue();
        verify(eventPublisher, times(1)).publishEvent(new BudgetEpuise(CAMPAIGN_ID));
    }
}
