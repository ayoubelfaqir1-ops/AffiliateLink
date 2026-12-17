package ma.youcode.affiliatelink.offer.listener;

import ma.youcode.affiliatelink.offer.api.BudgetEpuise;
import ma.youcode.affiliatelink.offer.service.CampaignService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
@DisplayName("Offer Module: BudgetEpuiseListener Unit Tests (US8)")
class BudgetEpuiseListenerTest {

    @Mock
    private CampaignService campaignService;

    @InjectMocks
    private BudgetEpuiseListener listener;

    @Test
    @DisplayName("R-37: BudgetEpuise triggers pauseOnBudgetExhausted")
    void pausesCampaignOnBudgetExhaustedEvent() {
        listener.onBudgetEpuise(new BudgetEpuise(7L));

        verify(campaignService).pauseOnBudgetExhausted(7L);
    }
}
