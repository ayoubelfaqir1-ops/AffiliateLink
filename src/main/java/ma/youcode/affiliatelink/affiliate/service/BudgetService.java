package ma.youcode.affiliatelink.affiliate.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import ma.youcode.affiliatelink.affiliate.entity.CampaignBudget;
import ma.youcode.affiliatelink.affiliate.repository.CampaignBudgetRepository;
import ma.youcode.affiliatelink.offer.api.BudgetEpuise;
import ma.youcode.affiliatelink.offer.api.CampaignDto;
import ma.youcode.affiliatelink.offer.api.PayoutModel;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * US4 - Manages campaign budget reservations under a pessimistic row lock (F-04, R-21..R-25, ADR-0001).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BudgetService {

    private static final BigDecimal ONE_HUNDRED = new BigDecimal("100");

    private final CampaignBudgetRepository campaignBudgetRepository;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * Computes the commission amount for a campaign (R-21).
     * Fixed models use payoutValue; CPA_PERCENT uses conversionAmount * payoutValue / 100 (scale 2, HALF_UP).
     */
    public BigDecimal calculateCommissionAmount(CampaignDto campaign, BigDecimal conversionAmount) {
        if (campaign.payoutModel() == PayoutModel.CPA_PERCENT) {
            if (conversionAmount == null) {
                throw new IllegalArgumentException("conversionAmount is required for CPA_PERCENT");
            }
            return conversionAmount
                    .multiply(campaign.payoutValue())
                    .divide(ONE_HUNDRED, 2, RoundingMode.HALF_UP);
        }
        return campaign.payoutValue().setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * Attempts to reserve {@code amount} from the campaign's budget inside the caller's transaction.
     * Acquires a PESSIMISTIC_WRITE lock on the ledger row (R-23) and publishes {@link BudgetEpuise} once
     * when the remaining budget can no longer pay another commission (R-25).
     *
     * @return true if reserved, false if remaining budget is insufficient (R-24)
     */
    @Transactional
    public boolean tryReserve(CampaignDto campaign, BigDecimal amount) {
        campaignBudgetRepository.insertIfAbsent(campaign.id(), campaign.budget());

        CampaignBudget budget = campaignBudgetRepository.findByCampaignIdForUpdate(campaign.id())
                .orElseThrow(() -> new IllegalStateException("Budget row missing for campaign " + campaign.id()));

        if (!budget.canReserve(amount)) {
            log.info("Budget insufficient for campaign {}: committed={}, requested={}, total={}",
                    campaign.id(), budget.getCommitted(), amount, budget.getTotalBudget());
            return false;
        }

        budget.addCommitted(amount);

        if (!budget.isExhausted() && isExhausted(campaign, budget.remaining())) {
            budget.markExhausted();
            eventPublisher.publishEvent(new BudgetEpuise(campaign.id()));
            log.info("Campaign {} budget exhausted (committed={}, total={})",
                    campaign.id(), budget.getCommitted(), budget.getTotalBudget());
        }

        campaignBudgetRepository.save(budget);
        return true;
    }

    /**
     * Releases {@code amount} back to the campaign budget when a commission is refused (R-29, ADR-0001).
     * Acquires the same PESSIMISTIC_WRITE lock inside the caller's transaction.
     */
    @Transactional
    public void release(Long campaignId, BigDecimal amount) {
        CampaignBudget budget = campaignBudgetRepository.findByCampaignIdForUpdate(campaignId)
                .orElseThrow(() -> new IllegalStateException("Budget row missing for campaign " + campaignId));

        budget.releaseCommitted(amount);
        campaignBudgetRepository.save(budget);
        log.info("Released {} MAD back to campaign {} budget (committed={})",
                amount, campaignId, budget.getCommitted());
    }

    private static boolean isExhausted(CampaignDto campaign, BigDecimal remaining) {
        if (campaign.payoutModel() == PayoutModel.CPA_PERCENT) {
            return remaining.compareTo(BigDecimal.ZERO) == 0;
        }
        return remaining.compareTo(campaign.payoutValue()) < 0;
    }
}
