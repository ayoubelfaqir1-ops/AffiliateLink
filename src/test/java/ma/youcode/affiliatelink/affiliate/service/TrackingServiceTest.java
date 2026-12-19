package ma.youcode.affiliatelink.affiliate.service;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import ma.youcode.affiliatelink.affiliate.config.AffiliateProperties;
import ma.youcode.affiliatelink.affiliate.entity.Click;
import ma.youcode.affiliatelink.affiliate.entity.Commission;
import ma.youcode.affiliatelink.affiliate.entity.CommissionStatus;
import ma.youcode.affiliatelink.affiliate.entity.Participation;
import ma.youcode.affiliatelink.affiliate.repository.ClickRepository;
import ma.youcode.affiliatelink.affiliate.repository.CommissionRepository;
import ma.youcode.affiliatelink.affiliate.repository.ParticipationRepository;
import ma.youcode.affiliatelink.common.exception.ResourceNotFoundException;
import ma.youcode.affiliatelink.common.metrics.AffiliateMetrics;
import ma.youcode.affiliatelink.offer.api.CampaignDto;
import ma.youcode.affiliatelink.offer.api.CampaignStatus;
import ma.youcode.affiliatelink.offer.api.OfferApi;
import ma.youcode.affiliatelink.offer.api.PayoutModel;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;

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
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 9);
    private static final AffiliateProperties PROPERTIES = new AffiliateProperties(
            "http://localhost:8081",
            "test-secret",
            Duration.ofDays(30),
            Duration.ofMinutes(10),
            new AffiliateProperties.Postback(new AffiliateProperties.Postback.RateLimit(60))
    );

    @Mock
    private ParticipationRepository participationRepository;

    @Mock
    private ClickRepository clickRepository;

    @Mock
    private OfferApi offerApi;

    @Mock
    private IpHashService ipHashService;

    @Mock
    private CommissionRepository commissionRepository;

    @Mock
    private BudgetService budgetService;

    private SimpleMeterRegistry meterRegistry;
    private AffiliateMetrics affiliateMetrics;
    private TrackingService trackingService;

    @BeforeEach
    void setUp() {
        Clock fixedClock = Clock.fixed(NOW, ZoneOffset.UTC);
        meterRegistry = new SimpleMeterRegistry();
        affiliateMetrics = new AffiliateMetrics(meterRegistry);
        trackingService = new TrackingService(
                participationRepository, clickRepository, commissionRepository, budgetService,
                offerApi, ipHashService, PROPERTIES, affiliateMetrics, fixedClock
        );
    }

    private Participation activeParticipation() {
        return new Participation(10L, 20L, 30L, "abc1234567", NOW.minusSeconds(3600));
    }

    private CampaignDto campaignWithStatus(CampaignStatus status) {
        return new CampaignDto(
                20L, 5L, 30L, "https://brand.example.com/product",
                "Cream Promo", TODAY.minusDays(1), TODAY.plusDays(30),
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
        assertThat(meterRegistry.get("affiliate.clics").tag("facturable", "true").counter().count())
                .isEqualTo(1.0);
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

    private CampaignDto campaignWithLandingUrl(String landingUrl) {
        return new CampaignDto(
                20L, 5L, 30L, landingUrl,
                "Cream Promo", TODAY.minusDays(1), TODAY.plusDays(30),
                new BigDecimal("1000.00"), PayoutModel.CPC, new BigDecimal("400.00"), CampaignStatus.ACTIVE
        );
    }

    @Test
    @DisplayName("R-06: existing query string (and its encoding) is preserved, aff_click_id appended")
    void existingQueryStringIsPreservedExactly() {
        when(participationRepository.findByCode("abc1234567")).thenReturn(Optional.of(activeParticipation()));
        when(offerApi.getCampaignById(20L))
                .thenReturn(campaignWithLandingUrl("https://brand.example.com/p?utm=ig&name=cr%C3%A8me"));
        when(ipHashService.hash("1.2.3.4")).thenReturn("a".repeat(64));

        URI redirect = trackingService.trackAndResolveRedirect("abc1234567", "1.2.3.4");

        assertThat(redirect.getRawQuery())
                .startsWith("utm=ig&name=cr%C3%A8me&aff_click_id=")
                .doesNotContain("%25");
    }

    @Test
    @DisplayName("Landing URL that is not http(s) - 404 and no click saved")
    void nonHttpLandingUrlIsRejected() {
        when(participationRepository.findByCode("abc1234567")).thenReturn(Optional.of(activeParticipation()));
        when(offerApi.getCampaignById(20L)).thenReturn(campaignWithLandingUrl("javascript:alert(1)"));

        assertThatThrownBy(() -> trackingService.trackAndResolveRedirect("abc1234567", "1.2.3.4"))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(clickRepository, never()).save(any());
    }

    @Test
    @DisplayName("R-07: every 404 uses the same message, so a visitor cannot tell which case it was")
    void allRejectionsShareTheSameMessage() {
        when(participationRepository.findByCode("unknown")).thenReturn(Optional.empty());
        when(participationRepository.findByCode("abc1234567")).thenReturn(Optional.of(activeParticipation()));
        when(offerApi.getCampaignById(20L)).thenReturn(campaignWithStatus(CampaignStatus.PAUSED));

        assertThatThrownBy(() -> trackingService.trackAndResolveRedirect("unknown", "1.2.3.4"))
                .hasMessage("Affiliate link not found");
        assertThatThrownBy(() -> trackingService.trackAndResolveRedirect("abc1234567", "1.2.3.4"))
                .hasMessage("Affiliate link not found");
    }

    @Test
    @DisplayName("R-09: neither the clear IP nor the link code appears in any log line")
    void clearIpAndCodeAreNeverLogged() {
        Logger root = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        Level previous = root.getLevel();
        root.setLevel(Level.DEBUG);
        ListAppender<ILoggingEvent> logs = new ListAppender<>();
        logs.start();
        root.addAppender(logs);
        try {
            when(participationRepository.findByCode("abc1234567")).thenReturn(Optional.of(activeParticipation()));
            when(offerApi.getCampaignById(20L)).thenReturn(campaignWithStatus(CampaignStatus.ACTIVE));
            when(ipHashService.hash("203.0.113.77")).thenReturn("b".repeat(64));
            when(participationRepository.findByCode("secret-code-xyz")).thenReturn(Optional.empty());

            trackingService.trackAndResolveRedirect("abc1234567", "203.0.113.77");
            assertThatThrownBy(() -> trackingService.trackAndResolveRedirect("secret-code-xyz", "203.0.113.77"))
                    .isInstanceOf(ResourceNotFoundException.class);

            assertThat(logs.list).isNotEmpty();
            assertThat(logs.list).noneMatch(e -> e.getFormattedMessage().contains("203.0.113.77"));
            assertThat(logs.list).noneMatch(e -> e.getFormattedMessage().contains("secret-code-xyz"));
            assertThat(logs.list)
                    .filteredOn(e -> e.getKeyValuePairs() != null)
                    .flatExtracting(ILoggingEvent::getKeyValuePairs)
                    .noneMatch(kv -> String.valueOf(kv.value).contains("203.0.113.77")
                            || String.valueOf(kv.value).contains("secret-code-xyz"));
            assertThat(logs.list)
                    .filteredOn(e -> e.getKeyValuePairs() != null)
                    .flatExtracting(ILoggingEvent::getKeyValuePairs)
                    .anyMatch(kv -> "event".equals(kv.key) && "click.recorded".equals(kv.value));
            assertThat(logs.list)
                    .filteredOn(e -> e.getKeyValuePairs() != null)
                    .flatExtracting(ILoggingEvent::getKeyValuePairs)
                    .anyMatch(kv -> "event".equals(kv.key) && "click.rejected".equals(kv.value));
        } finally {
            root.detachAppender(logs);
            root.setLevel(previous);
        }
    }

    private CampaignDto activeCampaignBetween(LocalDate start, LocalDate end) {
        return new CampaignDto(
                20L, 5L, 30L, "https://brand.example.com/product",
                "Cream Promo", start, end,
                new BigDecimal("1000.00"), PayoutModel.CPC, new BigDecimal("400.00"), CampaignStatus.ACTIVE
        );
    }

    @Test
    @DisplayName("End date passed but status still ACTIVE - 404 and no click saved")
    void endedByDateIsRejected() {
        when(participationRepository.findByCode("abc1234567")).thenReturn(Optional.of(activeParticipation()));
        when(offerApi.getCampaignById(20L))
                .thenReturn(activeCampaignBetween(TODAY.minusDays(30), TODAY.minusDays(1)));

        assertThatThrownBy(() -> trackingService.trackAndResolveRedirect("abc1234567", "1.2.3.4"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Affiliate link not found");
        verify(clickRepository, never()).save(any());
    }

    @Test
    @DisplayName("Start date in the future but status ACTIVE - 404 and no click saved")
    void notStartedYetIsRejected() {
        when(participationRepository.findByCode("abc1234567")).thenReturn(Optional.of(activeParticipation()));
        when(offerApi.getCampaignById(20L))
                .thenReturn(activeCampaignBetween(TODAY.plusDays(1), TODAY.plusDays(30)));

        assertThatThrownBy(() -> trackingService.trackAndResolveRedirect("abc1234567", "1.2.3.4"))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(clickRepository, never()).save(any());
    }

    @Test
    @DisplayName("The end date itself is still a running day (inclusive bound)")
    void lastDayStillRedirects() {
        when(participationRepository.findByCode("abc1234567")).thenReturn(Optional.of(activeParticipation()));
        when(offerApi.getCampaignById(20L)).thenReturn(activeCampaignBetween(TODAY.minusDays(30), TODAY));
        when(ipHashService.hash("1.2.3.4")).thenReturn("a".repeat(64));

        URI redirect = trackingService.trackAndResolveRedirect("abc1234567", "1.2.3.4");

        assertThat(redirect.toString()).contains("aff_click_id=");
        verify(clickRepository).save(any(Click.class));
    }

    @Test
    @DisplayName("The start date itself is already a running day (inclusive bound)")
    void firstDayRedirects() {
        when(participationRepository.findByCode("abc1234567")).thenReturn(Optional.of(activeParticipation()));
        when(offerApi.getCampaignById(20L)).thenReturn(activeCampaignBetween(TODAY, TODAY.plusDays(30)));
        when(ipHashService.hash("1.2.3.4")).thenReturn("a".repeat(64));

        trackingService.trackAndResolveRedirect("abc1234567", "1.2.3.4");

        verify(clickRepository).save(any(Click.class));
    }

    @Test
    @DisplayName("R-19: CPC billable click reserves budget and creates an EN_ATTENTE commission")
    void cpcBillableClickCreatesCommission() {
        Participation participation = activeParticipation();
        CampaignDto cpcCampaign = new CampaignDto(
                20L, 5L, 30L, "https://brand.example.com/product",
                "Serum", TODAY.minusDays(1), TODAY.plusDays(30),
                new BigDecimal("1000.00"), PayoutModel.CPC, new BigDecimal("400.00"), CampaignStatus.ACTIVE
        );
        when(participationRepository.findByCode("abc1234567")).thenReturn(Optional.of(participation));
        when(offerApi.getCampaignById(20L)).thenReturn(cpcCampaign);
        when(ipHashService.hash("1.2.3.4")).thenReturn("a".repeat(64));
        when(clickRepository.save(any(Click.class))).thenAnswer(inv -> inv.getArgument(0));
        when(budgetService.calculateCommissionAmount(cpcCampaign, null)).thenReturn(new BigDecimal("400.00"));
        when(budgetService.tryReserve(cpcCampaign, new BigDecimal("400.00"))).thenReturn(true);

        URI redirect = trackingService.trackAndResolveRedirect("abc1234567", "1.2.3.4");

        assertThat(redirect.toString()).contains("aff_click_id=");
        ArgumentCaptor<Commission> captor = ArgumentCaptor.forClass(Commission.class);
        verify(commissionRepository).save(captor.capture());
        Commission saved = captor.getValue();
        assertThat(saved.getStatus()).isEqualTo(CommissionStatus.EN_ATTENTE);
        assertThat(saved.getAmount()).isEqualByComparingTo("400.00");
        assertThat(saved.getCampaignId()).isEqualTo(20L);
        assertThat(saved.getPublisherId()).isEqualTo(10L);
    }

    @Test
    @DisplayName("R-19: CPC non-billable click redirects without reserving budget or creating a commission")
    void cpcNonBillableClickCreatesNoCommission() {
        Participation participation = activeParticipation();
        CampaignDto cpcCampaign = new CampaignDto(
                20L, 5L, 30L, "https://brand.example.com/product",
                "Serum", TODAY.minusDays(1), TODAY.plusDays(30),
                new BigDecimal("1000.00"), PayoutModel.CPC, new BigDecimal("400.00"), CampaignStatus.ACTIVE
        );
        when(participationRepository.findByCode("abc1234567")).thenReturn(Optional.of(participation));
        when(offerApi.getCampaignById(20L)).thenReturn(cpcCampaign);
        when(ipHashService.hash("1.2.3.4")).thenReturn("a".repeat(64));
        when(clickRepository.existsByParticipationIdAndIpHashAndBillableTrueAndCreatedAtAfter(
                participation.getId(), "a".repeat(64), NOW.minus(Duration.ofMinutes(10))
        )).thenReturn(true);

        URI redirect = trackingService.trackAndResolveRedirect("abc1234567", "1.2.3.4");

        assertThat(redirect.toString()).contains("aff_click_id=");
        verifyNoInteractions(budgetService, commissionRepository);
    }

    @Test
    @DisplayName("R-24: CPC billable click with insufficient budget still redirects 302 and stores click without commission")
    void cpcInsufficientBudgetRedirectsWithoutCommission() {
        Participation participation = activeParticipation();
        CampaignDto cpcCampaign = new CampaignDto(
                20L, 5L, 30L, "https://brand.example.com/product",
                "Serum", TODAY.minusDays(1), TODAY.plusDays(30),
                new BigDecimal("1000.00"), PayoutModel.CPC, new BigDecimal("400.00"), CampaignStatus.ACTIVE
        );
        when(participationRepository.findByCode("abc1234567")).thenReturn(Optional.of(participation));
        when(offerApi.getCampaignById(20L)).thenReturn(cpcCampaign);
        when(ipHashService.hash("1.2.3.4")).thenReturn("a".repeat(64));
        when(clickRepository.save(any(Click.class))).thenAnswer(inv -> inv.getArgument(0));
        when(budgetService.calculateCommissionAmount(cpcCampaign, null)).thenReturn(new BigDecimal("400.00"));
        when(budgetService.tryReserve(cpcCampaign, new BigDecimal("400.00"))).thenReturn(false);

        URI redirect = trackingService.trackAndResolveRedirect("abc1234567", "1.2.3.4");

        assertThat(redirect.toString()).contains("aff_click_id=");
        verify(clickRepository).save(any(Click.class));
        verify(commissionRepository, never()).save(any());
    }

    @Test
    @DisplayName("US1: custom clickDedupWindow from AffiliateProperties overrides the 10-minute default")
    void customClickDedupWindowIsApplied() {
        AffiliateProperties customProps = new AffiliateProperties(
                "http://localhost:8081",
                "test-secret",
                Duration.ofDays(30),
                Duration.ofMinutes(30),
                new AffiliateProperties.Postback(new AffiliateProperties.Postback.RateLimit(60))
        );
        TrackingService customService = new TrackingService(
                participationRepository, clickRepository, commissionRepository, budgetService,
                offerApi, ipHashService, customProps, affiliateMetrics, Clock.fixed(NOW, ZoneOffset.UTC)
        );
        Participation participation = activeParticipation();
        when(participationRepository.findByCode("abc1234567")).thenReturn(Optional.of(participation));
        when(offerApi.getCampaignById(20L)).thenReturn(campaignWithStatus(CampaignStatus.ACTIVE));
        when(ipHashService.hash("1.2.3.4")).thenReturn("a".repeat(64));
        when(clickRepository.existsByParticipationIdAndIpHashAndBillableTrueAndCreatedAtAfter(
                participation.getId(), "a".repeat(64), NOW.minus(Duration.ofMinutes(30))
        )).thenReturn(true);
        when(clickRepository.save(any(Click.class))).thenAnswer(inv -> inv.getArgument(0));

        customService.trackAndResolveRedirect("abc1234567", "1.2.3.4");

        ArgumentCaptor<Click> clickCaptor = ArgumentCaptor.forClass(Click.class);
        verify(clickRepository).save(clickCaptor.capture());
        assertThat(clickCaptor.getValue().isBillable()).isFalse();
    }
}
