package ma.youcode.affiliatelink.affiliate.service;

import ma.youcode.affiliatelink.affiliate.entity.Click;
import ma.youcode.affiliatelink.affiliate.entity.Participation;
import ma.youcode.affiliatelink.affiliate.repository.ClickRepository;
import ma.youcode.affiliatelink.affiliate.repository.ParticipationRepository;
import ma.youcode.affiliatelink.common.exception.ResourceNotFoundException;
import ma.youcode.affiliatelink.offer.api.CampaignDto;
import ma.youcode.affiliatelink.offer.api.CampaignStatus;
import ma.youcode.affiliatelink.offer.api.OfferApi;
import ma.youcode.affiliatelink.offer.api.PayoutModel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("Affiliate Module: TrackingService Unit Tests")
class TrackingServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-09T20:00:00Z");

    @Mock
    private ParticipationRepository participationRepository;

    @Mock
    private ClickRepository clickRepository;

    @Mock
    private OfferApi offerApi;

    @Mock
    private IpHashService ipHashService;

    private TrackingService trackingService;

    @BeforeEach
    void setUp() {
        Clock fixedClock = Clock.fixed(NOW, ZoneOffset.UTC);
        trackingService = new TrackingService(
                participationRepository, clickRepository, offerApi, ipHashService, fixedClock
        );
    }

    private Participation activeParticipation() {
        return new Participation(10L, 20L, 30L, "abc1234567", NOW.minusSeconds(3600));
    }

    private CampaignDto campaignWithStatus(CampaignStatus status) {
        return new CampaignDto(
                20L, 5L, 30L, "https://brand.example.com/product",
                "Cream Promo", LocalDate.now().minusDays(1), LocalDate.now().plusDays(30),
                new BigDecimal("1000.00"), PayoutModel.CPA_FIXED, new BigDecimal("50.00"), status
        );
    }

    @Test
    @DisplayName("S-02: first click records billable=true and returns landing URL with aff_click_id")
    void firstClickIsBillableAndRedirectsWithClickId() {
        Participation participation = activeParticipation();
        when(participationRepository.findByCode("abc1234567")).thenReturn(Optional.of(participation));
        when(offerApi.getCampaignById(20L)).thenReturn(campaignWithStatus(CampaignStatus.ACTIVE));
        when(ipHashService.hash("1.2.3.4")).thenReturn("a".repeat(64));
        when(clickRepository.existsByParticipationIdAndIpHashAndBillableTrueAndCreatedAtAfter(
                participation.getId(), "a".repeat(64), NOW.minus(Duration.ofMinutes(10))
        )).thenReturn(false);

        URI redirect = trackingService.trackAndResolveRedirect("abc1234567", "1.2.3.4");

        ArgumentCaptor<Click> clickCaptor = ArgumentCaptor.forClass(Click.class);
        verify(clickRepository).save(clickCaptor.capture());
        Click saved = clickCaptor.getValue();

        assertThat(saved.isBillable()).isTrue();
        assertThat(saved.getIpHash()).isEqualTo("a".repeat(64));
        assertThat(saved.getCreatedAt()).isEqualTo(NOW);
        assertThat(redirect.toString())
                .startsWith("https://brand.example.com/product?aff_click_id=")
                .endsWith(saved.getClickId().toString());
    }

    @Test
    @DisplayName("S-15: repeated click within 10 minutes records billable=false and still redirects")
    void repeatedClickWithin10MinutesIsNonBillable() {
        Participation participation = activeParticipation();
        when(participationRepository.findByCode("abc1234567")).thenReturn(Optional.of(participation));
        when(offerApi.getCampaignById(20L)).thenReturn(campaignWithStatus(CampaignStatus.ACTIVE));
        when(ipHashService.hash("1.2.3.4")).thenReturn("a".repeat(64));
        when(clickRepository.existsByParticipationIdAndIpHashAndBillableTrueAndCreatedAtAfter(
                participation.getId(), "a".repeat(64), NOW.minus(Duration.ofMinutes(10))
        )).thenReturn(true);

        URI redirect = trackingService.trackAndResolveRedirect("abc1234567", "1.2.3.4");

        ArgumentCaptor<Click> clickCaptor = ArgumentCaptor.forClass(Click.class);
        verify(clickRepository).save(clickCaptor.capture());
        assertThat(clickCaptor.getValue().isBillable()).isFalse();
        assertThat(redirect.toString()).contains("aff_click_id=" + clickCaptor.getValue().getClickId());
    }

    @Test
    @DisplayName("S-14: unknown code throws 404 and saves no click")
    void unknownCodeThrows404() {
        when(participationRepository.findByCode("unknown")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> trackingService.trackAndResolveRedirect("unknown", "1.2.3.4"))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(clickRepository, never()).save(any());
    }

    @Test
    @DisplayName("R-08: inactive participation throws 404 and saves no click")
    void inactiveParticipationThrows404() {
        Participation participation = activeParticipation();
        participation.deactivate();
        when(participationRepository.findByCode("abc1234567")).thenReturn(Optional.of(participation));

        assertThatThrownBy(() -> trackingService.trackAndResolveRedirect("abc1234567", "1.2.3.4"))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(clickRepository, never()).save(any());
    }

    @Test
    @DisplayName("R-08: paused campaign throws 404 and saves no click")
    void pausedCampaignThrows404() {
        when(participationRepository.findByCode("abc1234567")).thenReturn(Optional.of(activeParticipation()));
        when(offerApi.getCampaignById(20L)).thenReturn(campaignWithStatus(CampaignStatus.PAUSED));

        assertThatThrownBy(() -> trackingService.trackAndResolveRedirect("abc1234567", "1.2.3.4"))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(clickRepository, never()).save(any());
    }
}
