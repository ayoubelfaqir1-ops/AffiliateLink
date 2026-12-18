package ma.youcode.affiliatelink.offer.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;

/**
 * Daily job that transitions expired ACTIVE campaigns to ENDED (docs/spec.md §8 #7),
 * publishing CampagneTerminee so affiliate participations are deactivated (R-38).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ExpiredCampaignScheduler {

    private final CampaignService campaignService;
    private final Clock clock;

    @Scheduled(cron = "${offer.campaign.expiration-cron:0 5 0 * * *}", zone = "UTC")
    public void closeExpiredCampaigns() {
        int ended = campaignService.endExpiredCampaigns(LocalDate.now(clock));
        if (ended > 0) {
            log.info("ExpiredCampaignScheduler ended {} expired campaign(s)", ended);
        }
    }
}
