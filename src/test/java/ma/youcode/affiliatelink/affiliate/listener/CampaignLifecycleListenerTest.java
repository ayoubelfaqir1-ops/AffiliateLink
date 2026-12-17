package ma.youcode.affiliatelink.affiliate.listener;

import ma.youcode.affiliatelink.affiliate.repository.ParticipationRepository;
import ma.youcode.affiliatelink.offer.api.CampagneMiseEnPause;
import ma.youcode.affiliatelink.offer.api.CampagneReactivee;
import ma.youcode.affiliatelink.offer.api.CampagneTerminee;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
@DisplayName("Affiliate Module: CampaignLifecycleListener Unit Tests (US8)")
class CampaignLifecycleListenerTest {

    @Mock
    private ParticipationRepository participationRepository;

    @InjectMocks
    private CampaignLifecycleListener listener;

    @Test
    @DisplayName("R-38: CampagneMiseEnPause deactivates participations")
    void pausedDeactivatesParticipations() {
        listener.onCampaignPaused(new CampagneMiseEnPause(7L));
        verify(participationRepository).deactivateByCampaignId(7L);
    }

    @Test
    @DisplayName("R-38: CampagneTerminee deactivates participations")
    void endedDeactivatesParticipations() {
        listener.onCampaignEnded(new CampagneTerminee(7L));
        verify(participationRepository).deactivateByCampaignId(7L);
    }

    @Test
    @DisplayName("R-42: CampagneReactivee reactivates participations")
    void reactivatedReactivatesParticipations() {
        listener.onCampaignReactivated(new CampagneReactivee(7L));
        verify(participationRepository).reactivateByCampaignId(7L);
    }
}
