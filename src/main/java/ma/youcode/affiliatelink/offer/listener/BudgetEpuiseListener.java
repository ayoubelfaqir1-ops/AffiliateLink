package ma.youcode.affiliatelink.offer.listener;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import ma.youcode.affiliatelink.offer.api.BudgetEpuise;
import ma.youcode.affiliatelink.offer.service.CampaignService;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

/**
 * US8 - Pauses an ACTIVE campaign when affiliate reports its budget is exhausted (F-08, R-37).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BudgetEpuiseListener {

    private final CampaignService campaignService;

    @ApplicationModuleListener
    public void onBudgetEpuise(BudgetEpuise event) {
        log.info("Received BudgetEpuise event for campaign ID: {}", event.campaignId());
        campaignService.pauseOnBudgetExhausted(event.campaignId());
    }
}
