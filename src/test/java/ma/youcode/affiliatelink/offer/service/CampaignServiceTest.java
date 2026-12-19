package ma.youcode.affiliatelink.offer.service;

import ma.youcode.affiliatelink.common.enums.Niche;
import ma.youcode.affiliatelink.common.exception.BusinessRuleException;
import ma.youcode.affiliatelink.common.exception.ResourceNotFoundException;
import ma.youcode.affiliatelink.common.metrics.AffiliateMetrics;
import ma.youcode.affiliatelink.offer.dto.CampaignResponse;
import ma.youcode.affiliatelink.offer.dto.UpdateCampaignStatusRequest;
import ma.youcode.affiliatelink.offer.entity.Campaign;
import ma.youcode.affiliatelink.offer.api.CampaignStatus;
import ma.youcode.affiliatelink.offer.api.CampagneMiseEnPause;
import ma.youcode.affiliatelink.offer.api.CampagneReactivee;
import ma.youcode.affiliatelink.offer.api.CampagneTerminee;
import ma.youcode.affiliatelink.offer.api.PayoutModel;
import ma.youcode.affiliatelink.offer.entity.Offre;
import ma.youcode.affiliatelink.offer.mapper.CampaignMapper;
import ma.youcode.affiliatelink.offer.repository.CampaignRepository;
import ma.youcode.affiliatelink.support.TestDataFactory;
import ma.youcode.affiliatelink.support.TestFixtures;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("Offer Module: CampaignService Unit Tests")
class CampaignServiceTest {

    @Mock
    private CampaignRepository campaignRepository;

    @Mock
    private CampaignMapper campaignMapper;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @Mock
    private AffiliateMetrics metrics;

    @InjectMocks
    private CampaignService campaignService;

    @Nested
    @DisplayName("getCampaigns tests")
    class GetCampaignsTests {

        @Test
        @DisplayName("Should return all campaigns when status filter is null")
        void shouldReturnAllCampaignsWhenFilterNull() {
            Campaign campaign = TestDataFactory.aCampaign();
            CampaignResponse response = new CampaignResponse(
                    1L,
                    TestFixtures.CAMPAIGN_NAME,
                    LocalDate.now().plusDays(1),
                    LocalDate.now().plusDays(30),
                    new BigDecimal("5000.00"),
                    PayoutModel.CPC,
                    new BigDecimal("1.50"),
                    CampaignStatus.DRAFT
            );

            when(campaignRepository.findAll()).thenReturn(List.of(campaign));
            when(campaignMapper.toResponse(campaign)).thenReturn(response);

            List<CampaignResponse> result = campaignService.getCampaigns(null);

            assertThat(result).hasSize(1);
            verify(campaignRepository).findAll();
            verify(campaignRepository, never()).findByStatus(any());
        }

        @Test
        @DisplayName("Should return filtered campaigns when status is provided")
        void shouldReturnFilteredCampaigns() {
            Campaign campaign = TestDataFactory.aCampaign();
            CampaignResponse response = new CampaignResponse(
                    1L,
                    TestFixtures.CAMPAIGN_NAME,
                    LocalDate.now().plusDays(1),
                    LocalDate.now().plusDays(30),
                    new BigDecimal("5000.00"),
                    PayoutModel.CPC,
                    new BigDecimal("1.50"),
                    CampaignStatus.ACTIVE
            );

            when(campaignRepository.findByStatus(CampaignStatus.ACTIVE)).thenReturn(List.of(campaign));
            when(campaignMapper.toResponse(campaign)).thenReturn(response);

            List<CampaignResponse> result = campaignService.getCampaigns(CampaignStatus.ACTIVE);

            assertThat(result).hasSize(1);
            verify(campaignRepository).findByStatus(CampaignStatus.ACTIVE);
            verify(campaignRepository, never()).findAll();
        }
    }

    @Nested
    @DisplayName("pauseActiveCampaignsForAdvertiser tests")
    class PauseActiveCampaignsTests {

        @Test
        @DisplayName("Should pause all active campaigns for a suspended advertiser")
        void shouldPauseActiveCampaigns() {
            Long advertiserId = 1L;
            Campaign campaign = TestDataFactory.aCampaign();
            // Transition to ACTIVE so pause() is valid
            campaign.transitionTo(CampaignStatus.ACTIVE, LocalDate.now());
            assertThat(campaign.getStatus()).isEqualTo(CampaignStatus.ACTIVE);

            when(campaignRepository.findByOffreAdvertiserIdAndStatus(advertiserId, CampaignStatus.ACTIVE))
                    .thenReturn(List.of(campaign));

            campaignService.pauseActiveCampaignsForAdvertiser(advertiserId);

            assertThat(campaign.getStatus()).isEqualTo(CampaignStatus.PAUSED);
            verify(campaignRepository).findByOffreAdvertiserIdAndStatus(advertiserId, CampaignStatus.ACTIVE);
        }
    }

    @Nested
    @DisplayName("updateStatus tests")
    class UpdateStatusTests {

        @Test
        @DisplayName("Should throw ResourceNotFoundException when campaign does not exist")
        void shouldThrowWhenNotFound() {
            when(campaignRepository.findById(TestFixtures.NON_EXISTING_ID)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> campaignService.updateStatus(TestFixtures.NON_EXISTING_ID, new UpdateCampaignStatusRequest(CampaignStatus.ACTIVE), 1L))
                    .isInstanceOf(ResourceNotFoundException.class);
        }

        @Test
        @DisplayName("R-43: non-owner changes campaign status → 403")
        void shouldThrowAccessDeniedWhenNonOwnerUpdatesStatus() {
            Offre offre = new Offre(10L, "Test Offer", "Description", "https://example.com", Niche.TECH);
            Campaign campaign = TestDataFactory.aCampaign();
            offre.addCampaign(campaign);

            when(campaignRepository.findById(1L)).thenReturn(Optional.of(campaign));

            assertThatThrownBy(() -> campaignService.updateStatus(1L, new UpdateCampaignStatusRequest(CampaignStatus.ACTIVE), 99L))
                    .isInstanceOf(AccessDeniedException.class)
                    .hasMessageContaining("own");
        }

        @Test
        @DisplayName("R-38 / R-42: updateStatus publishes CampagneMiseEnPause, CampagneReactivee, and CampagneTerminee")
        void shouldPublishLifecycleEventsOnStatusTransitions() {
            Offre offre = new Offre(10L, "Test Offer", "Description", "https://example.com", Niche.TECH);
            Campaign campaign = TestDataFactory.aCampaign();
            ReflectionTestUtils.setField(campaign, "id", 1L);
            ReflectionTestUtils.setField(campaign, "status", CampaignStatus.ACTIVE);
            offre.addCampaign(campaign);

            when(campaignRepository.findById(1L)).thenReturn(Optional.of(campaign));

            campaignService.updateStatus(1L, new UpdateCampaignStatusRequest(CampaignStatus.PAUSED), 10L);
            verify(eventPublisher).publishEvent(new CampagneMiseEnPause(1L));

            campaignService.updateStatus(1L, new UpdateCampaignStatusRequest(CampaignStatus.ACTIVE), 10L);
            verify(eventPublisher).publishEvent(new CampagneReactivee(1L));

            campaignService.updateStatus(1L, new UpdateCampaignStatusRequest(CampaignStatus.ENDED), 10L);
            verify(eventPublisher).publishEvent(new CampagneTerminee(1L));
        }

        @Test
        @DisplayName("R-37: pauseOnBudgetExhausted pauses ACTIVE campaign and publishes CampagneMiseEnPause once")
        void shouldPauseActiveCampaignOnBudgetExhaustedIdempotently() {
            Campaign campaign = TestDataFactory.aCampaign();
            ReflectionTestUtils.setField(campaign, "id", 7L);
            ReflectionTestUtils.setField(campaign, "status", CampaignStatus.ACTIVE);
            when(campaignRepository.findById(7L)).thenReturn(Optional.of(campaign));

            campaignService.pauseOnBudgetExhausted(7L);
            assertThat(campaign.getStatus()).isEqualTo(CampaignStatus.PAUSED);
            verify(eventPublisher, times(1)).publishEvent(new CampagneMiseEnPause(7L));
            verify(metrics, times(1)).recordCampaignPause(AffiliateMetrics.CampaignPauseCause.BUDGET_EPUISE);

            // Re-delivery is a no-op
            campaignService.pauseOnBudgetExhausted(7L);
            verifyNoMoreInteractions(eventPublisher);
        }

        @Test
        @DisplayName("endExpiredCampaigns ends expired ACTIVE campaigns and publishes CampagneTerminee")
        void shouldEndExpiredCampaignsAndPublishEvent() {
            Campaign expired = TestDataFactory.aCampaign();
            ReflectionTestUtils.setField(expired, "id", 8L);
            ReflectionTestUtils.setField(expired, "status", CampaignStatus.ACTIVE);
            LocalDate today = LocalDate.of(2026, 12, 17);

            when(campaignRepository.findByStatusAndEndDateBefore(CampaignStatus.ACTIVE, today))
                    .thenReturn(List.of(expired));

            int count = campaignService.endExpiredCampaigns(today);

            assertThat(count).isEqualTo(1);
            assertThat(expired.getStatus()).isEqualTo(CampaignStatus.ENDED);
            verify(eventPublisher).publishEvent(new CampagneTerminee(8L));
        }
    }
}

