package ma.youcode.affiliatelink.affiliate.service;

import ma.youcode.affiliatelink.affiliate.config.AffiliateProperties;
import ma.youcode.affiliatelink.affiliate.dto.ParticipationResponse;
import ma.youcode.affiliatelink.affiliate.entity.Participation;
import ma.youcode.affiliatelink.affiliate.repository.ParticipationRepository;
import ma.youcode.affiliatelink.common.exception.BusinessRuleException;
import ma.youcode.affiliatelink.common.exception.ResourceNotFoundException;
import ma.youcode.affiliatelink.offer.api.CampaignDto;
import ma.youcode.affiliatelink.offer.api.CampaignStatus;
import ma.youcode.affiliatelink.offer.api.OfferApi;
import ma.youcode.affiliatelink.offer.api.PayoutModel;
import ma.youcode.affiliatelink.profile.api.PublisherApi;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("Affiliate Module: ParticipationService Unit Tests (US1)")
class ParticipationServiceTest {

    private static final Long CAMPAIGN_ID = 7L;
    private static final Long PUBLISHER_ID = 5L;
    private static final Long ADVERTISER_ID = 20L;
    private static final String BASE_URL = "http://localhost:8081";
    private static final Instant NOW = Instant.parse("2026-12-09T10:00:00Z");
    private static final AffiliateProperties PROPERTIES = new AffiliateProperties(
            BASE_URL,
            "test-secret",
            Duration.ofDays(30),
            Duration.ofMinutes(10),
            new AffiliateProperties.Postback(new AffiliateProperties.Postback.RateLimit(60))
    );

    @Mock private ParticipationRepository participationRepository;
    @Mock private OfferApi offerApi;
    @Mock private PublisherApi publisherApi;
    @Mock private LinkCodeGenerator linkCodeGenerator;

    private ParticipationService service;

    @BeforeEach
    void setUp() {
        service = new ParticipationService(
                participationRepository, offerApi, publisherApi, linkCodeGenerator,
                PROPERTIES, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static CampaignDto campaign(CampaignStatus status) {
        return new CampaignDto(CAMPAIGN_ID, 3L, ADVERTISER_ID, "https://salma.example/creme-solaire",
                "Creme solaire", LocalDate.of(2026, 12, 1), LocalDate.of(2027, 1, 31),
                new BigDecimal("1000.00"), PayoutModel.CPA_FIXED, new BigDecimal("50.00"), status);
    }

    /** Happy-path stubs for the checks (steps 1 to 4). */
    private void givenJoinable() {
        when(offerApi.getCampaignById(CAMPAIGN_ID)).thenReturn(campaign(CampaignStatus.ACTIVE));
        when(publisherApi.isStatusActive(PUBLISHER_ID)).thenReturn(true);
        when(participationRepository.existsByPublisherIdAndCampaignId(PUBLISHER_ID, CAMPAIGN_ID)).thenReturn(false);
    }

    @Test
    @DisplayName("R-05: success - participation saved with advertiserId from campaign, joinedAt from clock, link built from base URL")
    void joinsActiveCampaign() {
        givenJoinable();
        when(linkCodeGenerator.generate()).thenReturn("aB3xK9pQ2z");
        when(participationRepository.existsByCode("aB3xK9pQ2z")).thenReturn(false);
        when(participationRepository.saveAndFlush(any(Participation.class))).thenAnswer(inv -> inv.getArgument(0));

        ParticipationResponse response = service.join(CAMPAIGN_ID, PUBLISHER_ID);

        ArgumentCaptor<Participation> captor = ArgumentCaptor.forClass(Participation.class);
        verify(participationRepository).saveAndFlush(captor.capture());
        Participation saved = captor.getValue();
        assertThat(saved.getPublisherId()).isEqualTo(PUBLISHER_ID);
        assertThat(saved.getCampaignId()).isEqualTo(CAMPAIGN_ID);
        assertThat(saved.getAdvertiserId()).isEqualTo(ADVERTISER_ID);
        assertThat(saved.getCode()).isEqualTo("aB3xK9pQ2z");
        assertThat(saved.isActive()).isTrue();
        assertThat(saved.getJoinedAt()).isEqualTo(NOW);

        assertThat(response.affiliateLink()).isEqualTo(BASE_URL + "/r/aB3xK9pQ2z");
        assertThat(response.campaignId()).isEqualTo(CAMPAIGN_ID);
        assertThat(response.active()).isTrue();
    }

    @Test
    @DisplayName("R-03: unknown campaign - 404, nothing else checked or saved")
    void unknownCampaign() {
        when(offerApi.getCampaignById(CAMPAIGN_ID)).thenThrow(new ResourceNotFoundException("Campaign not found with id: 7"));

        assertThatThrownBy(() -> service.join(CAMPAIGN_ID, PUBLISHER_ID))
                .isInstanceOf(ResourceNotFoundException.class);

        verifyNoInteractions(publisherApi, linkCodeGenerator);
        verify(participationRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("R-02: publisher not ACTIVE - 409, nothing saved")
    void publisherNotActive() {
        when(offerApi.getCampaignById(CAMPAIGN_ID)).thenReturn(campaign(CampaignStatus.ACTIVE));
        when(publisherApi.isStatusActive(PUBLISHER_ID)).thenReturn(false);

        assertThatThrownBy(() -> service.join(CAMPAIGN_ID, PUBLISHER_ID))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("not ACTIVE");

        verify(participationRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("R-03: campaign PAUSED - 409, nothing saved")
    void campaignNotActive() {
        when(offerApi.getCampaignById(CAMPAIGN_ID)).thenReturn(campaign(CampaignStatus.PAUSED));
        when(publisherApi.isStatusActive(PUBLISHER_ID)).thenReturn(true);

        assertThatThrownBy(() -> service.join(CAMPAIGN_ID, PUBLISHER_ID))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Campaign 7 is not ACTIVE");

        verify(participationRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("R-04: already participating - 409, nothing saved")
    void alreadyJoined() {
        when(offerApi.getCampaignById(CAMPAIGN_ID)).thenReturn(campaign(CampaignStatus.ACTIVE));
        when(publisherApi.isStatusActive(PUBLISHER_ID)).thenReturn(true);
        when(participationRepository.existsByPublisherIdAndCampaignId(PUBLISHER_ID, CAMPAIGN_ID)).thenReturn(true);

        assertThatThrownBy(() -> service.join(CAMPAIGN_ID, PUBLISHER_ID))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("already participates");

        verify(participationRepository, never()).saveAndFlush(any());
        verifyNoInteractions(linkCodeGenerator);
    }

    @Test
    @DisplayName("R-04: concurrent duplicate join hits the UNIQUE constraint - translated to 409, not 500")
    void concurrentDuplicateJoin() {
        givenJoinable();
        when(linkCodeGenerator.generate()).thenReturn("aB3xK9pQ2z");
        when(participationRepository.existsByCode(anyString())).thenReturn(false);
        when(participationRepository.saveAndFlush(any(Participation.class)))
                .thenThrow(new DataIntegrityViolationException("uk_affiliate_participations_pub_camp"));

        assertThatThrownBy(() -> service.join(CAMPAIGN_ID, PUBLISHER_ID))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("already participates");
    }

    @Test
    @DisplayName("R-05: link code collision - a new code is generated and used")
    void retriesOnCodeCollision() {
        givenJoinable();
        when(linkCodeGenerator.generate()).thenReturn("TAKEN00000", "FREE111111");
        when(participationRepository.existsByCode("TAKEN00000")).thenReturn(true);
        when(participationRepository.existsByCode("FREE111111")).thenReturn(false);
        when(participationRepository.saveAndFlush(any(Participation.class))).thenAnswer(inv -> inv.getArgument(0));

        ParticipationResponse response = service.join(CAMPAIGN_ID, PUBLISHER_ID);

        assertThat(response.code()).isEqualTo("FREE111111");
        verify(linkCodeGenerator, times(2)).generate();
    }

    @Test
    @DisplayName("R-05: 5 collisions in a row - gives up instead of looping forever")
    void givesUpAfterFiveCollisions() {
        givenJoinable();
        when(linkCodeGenerator.generate()).thenReturn("TAKEN00000");
        when(participationRepository.existsByCode("TAKEN00000")).thenReturn(true);

        assertThatThrownBy(() -> service.join(CAMPAIGN_ID, PUBLISHER_ID))
                .isInstanceOf(IllegalStateException.class);

        verify(linkCodeGenerator, times(5)).generate();
        verify(participationRepository, never()).saveAndFlush(any());
    }
}
