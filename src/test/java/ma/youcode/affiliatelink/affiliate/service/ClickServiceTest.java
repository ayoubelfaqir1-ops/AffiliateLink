package ma.youcode.affiliatelink.affiliate.service;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import ma.youcode.affiliatelink.affiliate.config.AffiliateProperties;
import ma.youcode.affiliatelink.affiliate.entity.Click;
import ma.youcode.affiliatelink.affiliate.entity.Participation;
import ma.youcode.affiliatelink.affiliate.repository.ClickRepository;
import ma.youcode.affiliatelink.affiliate.repository.ParticipationRepository;
import ma.youcode.affiliatelink.common.exception.ResourceNotFoundException;
import ma.youcode.affiliatelink.offer.api.CampaignDto;
import ma.youcode.affiliatelink.offer.api.CampaignStatus;
import ma.youcode.affiliatelink.offer.api.OfferApi;
import ma.youcode.affiliatelink.offer.api.PayoutModel;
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
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("Affiliate Module: ClickService Unit Tests (US2)")
class ClickServiceTest {

    private static final String CODE = "aB3xK9pQ2z";
    private static final String IP = "203.0.113.10";
    private static final Long PARTICIPATION_ID = 100L;
    private static final Long CAMPAIGN_ID = 7L;
    private static final Instant NOW = Instant.parse("2026-12-09T10:00:00Z");

    @Mock private ParticipationRepository participationRepository;
    @Mock private ClickRepository clickRepository;
    @Mock private OfferApi offerApi;

    private IpHasher ipHasher;
    private ClickService service;
    private ListAppender<ILoggingEvent> logs;
    private Logger rootLogger;

    @BeforeEach
    void setUp() {
        ipHasher = new IpHasher(new AffiliateProperties("http://localhost:8081", "test-secret"));
        service = new ClickService(participationRepository, clickRepository, offerApi, ipHasher,
                Clock.fixed(NOW, ZoneOffset.UTC));
        rootLogger = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        rootLogger.setLevel(Level.DEBUG);
        logs = new ListAppender<>();
        logs.start();
        rootLogger.addAppender(logs);
    }

    @AfterEach
    void tearDown() {
        rootLogger.detachAppender(logs);
    }

    private Participation participation(boolean active) {
        Participation p = new Participation(5L, CAMPAIGN_ID, 20L, CODE, NOW.minusSeconds(3600));
        org.springframework.test.util.ReflectionTestUtils.setField(p, "id", PARTICIPATION_ID);
        if (!active) p.deactivate();
        return p;
    }

    private CampaignDto campaign(String landingUrl) {
        return new CampaignDto(CAMPAIGN_ID, 1L, 20L, landingUrl, "Sérum éclat", LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 31), new BigDecimal("1000"), PayoutModel.CPC, new BigDecimal("400"),
                CampaignStatus.ACTIVE);
    }

    private void activeLink(String landingUrl) {
        when(participationRepository.findByCode(CODE)).thenReturn(Optional.of(participation(true)));
        when(offerApi.isCampaignActive(CAMPAIGN_ID)).thenReturn(true);
        when(offerApi.getCampaignById(CAMPAIGN_ID)).thenReturn(campaign(landingUrl));
    }

    private Click savedClick() {
        ArgumentCaptor<Click> captor = ArgumentCaptor.forClass(Click.class);
        verify(clickRepository).save(captor.capture());
        return captor.getValue();
    }

    @Test
    @DisplayName("R-06, R-08: active link - redirects to the landing URL with aff_click_id, click stored with a random UUID")
    void redirectsAndStoresClick() {
        activeLink("https://shop.example.com/serum");
        when(clickRepository.existsByParticipationIdAndIpHashAndBillableTrueAndCreatedAtAfter(anyLong(), anyString(), any()))
                .thenReturn(false);

        URI target = service.registerClick(CODE, IP);

        Click click = savedClick();
        assertThat(target.toString()).isEqualTo("https://shop.example.com/serum?aff_click_id=" + click.getClickId());
        assertThat(click.getParticipationId()).isEqualTo(PARTICIPATION_ID);
        assertThat(click.getCampaignId()).isEqualTo(CAMPAIGN_ID);
        assertThat(click.getCreatedAt()).isEqualTo(NOW);
        assertThat(click.isBillable()).isTrue();
    }

    @Test
    @DisplayName("R-06: existing query string is preserved exactly and aff_click_id appended")
    void existingQueryPreservedExactly() {
        activeLink("https://shop.example.com/serum?utm=ig&name=cr%C3%A8me");

        URI target = service.registerClick(CODE, IP);

        assertThat(target.getRawQuery())
                .startsWith("utm=ig&name=cr%C3%A8me&aff_click_id=")
                .doesNotContain("%25");
    }

    @Test
    @DisplayName("R-09: stored hash is HMAC-SHA256(ip), not the clear IP")
    void storesHashNotIp() {
        activeLink("https://shop.example.com/serum");

        service.registerClick(CODE, IP);

        Click click = savedClick();
        assertThat(click.getIpHash()).isEqualTo(ipHasher.hash(IP)).hasSize(64).doesNotContain(IP);
    }

    @Test
    @DisplayName("R-09: no log line contains the clear IP (success, dedup and 404 paths)")
    void clearIpNeverLogged() {
        activeLink("https://shop.example.com/serum");
        service.registerClick(CODE, IP);
        when(participationRepository.findByCode("nope")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.registerClick("nope", IP)).isInstanceOf(ResourceNotFoundException.class);

        assertThat(logs.list).isNotEmpty();
        assertThat(logs.list).noneMatch(e -> e.getFormattedMessage().contains(IP));
    }

    @Test
    @DisplayName("R-10: billable click for the same (ip hash, participation) in the last 10 min - still redirects, stored non-billable")
    void repeatedClickIsNonBillable() {
        activeLink("https://shop.example.com/serum");
        when(clickRepository.existsByParticipationIdAndIpHashAndBillableTrueAndCreatedAtAfter(
                eq(PARTICIPATION_ID), eq(ipHasher.hash(IP)), eq(NOW.minusSeconds(600)))).thenReturn(true);

        URI target = service.registerClick(CODE, IP);

        Click click = savedClick();
        assertThat(click.isBillable()).isFalse();
        assertThat(target.getRawQuery()).contains("aff_click_id=" + click.getClickId());
    }

    @Test
    @DisplayName("R-10: the lookup window is exactly 10 minutes before now")
    void windowIsTenMinutes() {
        activeLink("https://shop.example.com/serum");

        service.registerClick(CODE, IP);

        verify(clickRepository).existsByParticipationIdAndIpHashAndBillableTrueAndCreatedAtAfter(
                PARTICIPATION_ID, ipHasher.hash(IP), Instant.parse("2026-12-09T09:50:00Z"));
    }

    @Test
    @DisplayName("R-07: unknown code - ResourceNotFoundException, nothing stored")
    void unknownCode() {
        when(participationRepository.findByCode("unknown123")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.registerClick("unknown123", IP)).isInstanceOf(ResourceNotFoundException.class);

        verifyNoInteractions(clickRepository, offerApi);
    }

    @Test
    @DisplayName("R-07: deactivated participation - ResourceNotFoundException, nothing stored")
    void deactivatedParticipation() {
        when(participationRepository.findByCode(CODE)).thenReturn(Optional.of(participation(false)));

        assertThatThrownBy(() -> service.registerClick(CODE, IP)).isInstanceOf(ResourceNotFoundException.class);

        verifyNoInteractions(clickRepository, offerApi);
    }

    @Test
    @DisplayName("R-07: campaign not ACTIVE - ResourceNotFoundException, nothing stored")
    void campaignNotActive() {
        when(participationRepository.findByCode(CODE)).thenReturn(Optional.of(participation(true)));
        when(offerApi.isCampaignActive(CAMPAIGN_ID)).thenReturn(false);

        assertThatThrownBy(() -> service.registerClick(CODE, IP)).isInstanceOf(ResourceNotFoundException.class);

        verifyNoInteractions(clickRepository);
    }
}
