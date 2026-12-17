package ma.youcode.affiliatelink.affiliate.listener;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import ma.youcode.affiliatelink.affiliate.repository.ParticipationRepository;
import ma.youcode.affiliatelink.offer.api.CampagneMiseEnPause;
import ma.youcode.affiliatelink.offer.api.CampagneReactivee;
import ma.youcode.affiliatelink.offer.api.CampagneTerminee;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

/**
 * US8 - Keeps affiliate participations in sync with campaign status events (F-08, R-38, R-40, R-42).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CampaignLifecycleListener {

    private final ParticipationRepository participationRepository;

    @ApplicationModuleListener
    public void onCampaignPaused(CampagneMiseEnPause event) {
        int updated = participationRepository.deactivateByCampaignId(event.campaignId());
        log.info("CampagneMiseEnPause {}: deactivated {} participation(s)", event.campaignId(), updated);
    }

    @ApplicationModuleListener
    public void onCampaignEnded(CampagneTerminee event) {
        int updated = participationRepository.deactivateByCampaignId(event.campaignId());
        log.info("CampagneTerminee {}: deactivated {} participation(s)", event.campaignId(), updated);
    }

    @ApplicationModuleListener
    public void onCampaignReactivated(CampagneReactivee event) {
        int updated = participationRepository.reactivateByCampaignId(event.campaignId());
        log.info("CampagneReactivee {}: reactivated {} participation(s)", event.campaignId(), updated);
    }
}
