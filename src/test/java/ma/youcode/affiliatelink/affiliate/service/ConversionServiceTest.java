package ma.youcode.affiliatelink.affiliate.service;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationHandler;
import io.micrometer.observation.ObservationRegistry;
import ma.youcode.affiliatelink.affiliate.config.AffiliateProperties;
import ma.youcode.affiliatelink.affiliate.dto.PostbackRequest;
import ma.youcode.affiliatelink.affiliate.entity.Click;
import ma.youcode.affiliatelink.affiliate.entity.Commission;
import ma.youcode.affiliatelink.affiliate.entity.CommissionStatus;
import ma.youcode.affiliatelink.affiliate.entity.Conversion;
import ma.youcode.affiliatelink.affiliate.entity.ConversionType;
import ma.youcode.affiliatelink.affiliate.entity.Participation;
import ma.youcode.affiliatelink.affiliate.repository.ClickRepository;
import ma.youcode.affiliatelink.affiliate.repository.CommissionRepository;
import ma.youcode.affiliatelink.affiliate.repository.ConversionRepository;
import ma.youcode.affiliatelink.affiliate.repository.ParticipationRepository;
import ma.youcode.affiliatelink.common.exception.BusinessRuleException;
import ma.youcode.affiliatelink.common.exception.InvalidRequestException;
import ma.youcode.affiliatelink.common.exception.ResourceNotFoundException;
import ma.youcode.affiliatelink.common.metrics.AffiliateMetrics;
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
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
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
@DisplayName("Affiliate Module: ConversionService Unit Tests (US3)")
class ConversionServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-10T12:00:00Z");
    private static final Long ADVERTISER_ID = 20L;
    private static final Long OTHER_ADVERTISER_ID = 99L;
    private static final Long CAMPAIGN_ID = 7L;
    private static final Long CLICK_DB_ID = 42L;
    private static final UUID CLICK_UUID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final String ORDER_ID = "CMD-1001";
    private static final AffiliateProperties PROPERTIES = new AffiliateProperties(
            "http://localhost:8081",
            "test-secret",
            Duration.ofDays(30),
            Duration.ofMinutes(10),
            new AffiliateProperties.Postback(new AffiliateProperties.Postback.RateLimit(60))
    );

    @Mock private ConversionRepository conversionRepository;
    @Mock private ClickRepository clickRepository;
    @Mock private ParticipationRepository participationRepository;
    @Mock private CommissionRepository commissionRepository;
    @Mock private BudgetService budgetService;
    @Mock private OfferApi offerApi;

    private SimpleMeterRegistry meterRegistry;
    private AffiliateMetrics affiliateMetrics;
    private ConversionService service;

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();
        affiliateMetrics = new AffiliateMetrics(meterRegistry);
        service = new ConversionService(
                conversionRepository, clickRepository, participationRepository,
                commissionRepository, budgetService, offerApi, PROPERTIES, affiliateMetrics,
                ObservationRegistry.NOOP, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    // ---------- fixtures ----------

    private static Click click(Instant createdAt) {
        Click click = new Click(CLICK_UUID, 100L, CAMPAIGN_ID, "a".repeat(64), true, createdAt);
        ReflectionTestUtils.setField(click, "id", CLICK_DB_ID);
        return click;
    }

    private static CampaignDto campaign(PayoutModel model, CampaignStatus status, Long advertiserId) {
        return new CampaignDto(CAMPAIGN_ID, 1L, advertiserId, "https://brand.example.com/p", "Crème solaire",
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31), new BigDecimal("1000"),
                model, new BigDecimal("50"), status);
    }

    private static Conversion conversion(ConversionType type, BigDecimal amount) {
        Conversion conversion = new Conversion(CLICK_DB_ID, ADVERTISER_ID, ORDER_ID, type, amount, NOW);
        ReflectionTestUtils.setField(conversion, "id", 500L);
        return conversion;
    }

    private static PostbackRequest request(ConversionType type, BigDecimal amount) {
        return new PostbackRequest(CLICK_UUID, ORDER_ID, type, amount);
    }

    /** Stubs everything up to the campaign lookup: no duplicate, the click exists (created 1 hour ago). */
    private void validClickOn(CampaignDto campaign) {
        when(conversionRepository.findByAdvertiserIdAndOrderId(ADVERTISER_ID, ORDER_ID)).thenReturn(Optional.empty());
        when(clickRepository.findByClickId(CLICK_UUID)).thenReturn(Optional.of(click(NOW.minus(Duration.ofHours(1)))));
        when(offerApi.getCampaignById(CAMPAIGN_ID)).thenReturn(campaign);
    }

    /** Stubs the insert (returning `inserted`) and the re-read of the saved row. */
    private void insertReturns(int inserted, Conversion saved) {
        when(conversionRepository.insertIfAbsent(anyLong(), anyLong(), anyString(), anyString(), any(), any()))
                .thenReturn(inserted);
        when(conversionRepository.findByAdvertiserIdAndOrderId(ADVERTISER_ID, ORDER_ID))
                .thenReturn(Optional.empty(), Optional.of(saved));
        when(clickRepository.findById(CLICK_DB_ID)).thenReturn(Optional.of(click(NOW.minus(Duration.ofHours(1)))));
        if (inserted == 1) {
            when(budgetService.calculateCommissionAmount(any(), any())).thenReturn(new BigDecimal("50.00"));
            when(budgetService.tryReserve(any(), any())).thenReturn(true);
            Participation participation = new Participation(10L, CAMPAIGN_ID, ADVERTISER_ID, "code123456", NOW.minusSeconds(7200));
            ReflectionTestUtils.setField(participation, "id", 100L);
            when(participationRepository.findById(100L)).thenReturn(Optional.of(participation));
        }
    }

    private void assertNothingInserted() {
        verify(conversionRepository, never()).insertIfAbsent(any(), any(), any(), any(), any(), any());
    }

    // ---------- happy paths ----------

    @Test
    @DisplayName("S-03: SALE on a CPA_FIXED campaign - conversion created (created=true), public click UUID in the response")
    void saleOnCpaFixedIsCreated() {
        validClickOn(campaign(PayoutModel.CPA_FIXED, CampaignStatus.ACTIVE, ADVERTISER_ID));
        insertReturns(1, conversion(ConversionType.SALE, null));

        PostbackResult result = service.declare(ADVERTISER_ID, request(ConversionType.SALE, null));

        assertThat(result.created()).isTrue();
        assertThat(result.conversion().id()).isEqualTo(500L);
        assertThat(result.conversion().clickId()).isEqualTo(CLICK_UUID);
        assertThat(result.conversion().orderId()).isEqualTo(ORDER_ID);
        verify(conversionRepository).insertIfAbsent(CLICK_DB_ID, ADVERTISER_ID, ORDER_ID, "SALE", null, NOW);
    }

    @Test
    @DisplayName("SIGNUP on a CPL campaign - created")
    void signupOnCplIsCreated() {
        validClickOn(campaign(PayoutModel.CPL, CampaignStatus.ACTIVE, ADVERTISER_ID));
        insertReturns(1, conversion(ConversionType.SIGNUP, null));

        assertThat(service.declare(ADVERTISER_ID, request(ConversionType.SIGNUP, null)).created()).isTrue();
    }

    @Test
    @DisplayName("R-18: CPA_PERCENT with an amount - the amount is stored")
    void cpaPercentStoresAmount() {
        validClickOn(campaign(PayoutModel.CPA_PERCENT, CampaignStatus.ACTIVE, ADVERTISER_ID));
        insertReturns(1, conversion(ConversionType.SALE, new BigDecimal("120.00")));

        service.declare(ADVERTISER_ID, request(ConversionType.SALE, new BigDecimal("120.00")));

        verify(conversionRepository).insertIfAbsent(CLICK_DB_ID, ADVERTISER_ID, ORDER_ID, "SALE", new BigDecimal("120.00"), NOW);
    }

    @Test
    @DisplayName("R-18: amount sent on a CPA_FIXED campaign is ignored (stored as null)")
    void amountIgnoredForFixedModels() {
        validClickOn(campaign(PayoutModel.CPA_FIXED, CampaignStatus.ACTIVE, ADVERTISER_ID));
        insertReturns(1, conversion(ConversionType.SALE, null));

        service.declare(ADVERTISER_ID, request(ConversionType.SALE, new BigDecimal("99.00")));

        verify(conversionRepository).insertIfAbsent(CLICK_DB_ID, ADVERTISER_ID, ORDER_ID, "SALE", null, NOW);
    }

    // ---------- R-12 idempotence ----------

    @Test
    @DisplayName("R-12 / S-04: same (advertiser, orderId) - original returned, created=false, no other check, nothing inserted")
    void duplicateReturnsExisting() {
        when(conversionRepository.findByAdvertiserIdAndOrderId(ADVERTISER_ID, ORDER_ID))
                .thenReturn(Optional.of(conversion(ConversionType.SALE, null)));
        // the click is now 60 days old: the duplicate must still win (ADR-0003)
        when(clickRepository.findById(CLICK_DB_ID)).thenReturn(Optional.of(click(NOW.minus(Duration.ofDays(60)))));

        PostbackResult result = service.declare(ADVERTISER_ID, request(ConversionType.SALE, null));

        assertThat(result.created()).isFalse();
        assertThat(result.conversion().id()).isEqualTo(500L);
        assertNothingInserted();
        verifyNoInteractions(offerApi);
        verify(clickRepository, never()).findByClickId(any());
    }

    @Test
    @DisplayName("R-12: resend with a different type - still the original conversion, not an error")
    void duplicateWithDifferentTypeReturnsOriginal() {
        when(conversionRepository.findByAdvertiserIdAndOrderId(ADVERTISER_ID, ORDER_ID))
                .thenReturn(Optional.of(conversion(ConversionType.SALE, null)));
        when(clickRepository.findById(CLICK_DB_ID)).thenReturn(Optional.of(click(NOW)));

        PostbackResult result = service.declare(ADVERTISER_ID, request(ConversionType.SIGNUP, null));

        assertThat(result.created()).isFalse();
        assertThat(result.conversion().type()).isEqualTo(ConversionType.SALE);
    }

    @Test
    @DisplayName("R-12: concurrent identical postback won the race (insert returns 0) - created=false")
    void lostRaceReturnsExisting() {
        validClickOn(campaign(PayoutModel.CPA_FIXED, CampaignStatus.ACTIVE, ADVERTISER_ID));
        insertReturns(0, conversion(ConversionType.SALE, null));

        PostbackResult result = service.declare(ADVERTISER_ID, request(ConversionType.SALE, null));

        assertThat(result.created()).isFalse();
        assertThat(result.conversion().id()).isEqualTo(500L);
    }

    // ---------- rejections, in check order ----------

    @Test
    @DisplayName("R-13 / S-17: unknown clickId - 404, nothing inserted")
    void unknownClick() {
        when(conversionRepository.findByAdvertiserIdAndOrderId(ADVERTISER_ID, ORDER_ID)).thenReturn(Optional.empty());
        when(clickRepository.findByClickId(CLICK_UUID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.declare(ADVERTISER_ID, request(ConversionType.SALE, null)))
                .isInstanceOf(ResourceNotFoundException.class);
        assertNothingInserted();
    }

    @Test
    @DisplayName("R-14 / S-18: click of another advertiser's campaign - 403, nothing inserted")
    void otherAdvertisersClick() {
        validClickOn(campaign(PayoutModel.CPA_FIXED, CampaignStatus.ACTIVE, OTHER_ADVERTISER_ID));

        assertThatThrownBy(() -> service.declare(ADVERTISER_ID, request(ConversionType.SALE, null)))
                .isInstanceOf(AccessDeniedException.class);
        assertNothingInserted();
    }

    @Test
    @DisplayName("R-15 / S-19: click older than 30 days - 409, nothing inserted")
    void clickOlderThan30Days() {
        when(conversionRepository.findByAdvertiserIdAndOrderId(ADVERTISER_ID, ORDER_ID)).thenReturn(Optional.empty());
        when(clickRepository.findByClickId(CLICK_UUID))
                .thenReturn(Optional.of(click(NOW.minus(Duration.ofDays(30)).minusSeconds(1))));
        when(offerApi.getCampaignById(CAMPAIGN_ID)).thenReturn(campaign(PayoutModel.CPA_FIXED, CampaignStatus.ACTIVE, ADVERTISER_ID));

        assertThatThrownBy(() -> service.declare(ADVERTISER_ID, request(ConversionType.SALE, null)))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("30 days");
        assertNothingInserted();
    }

    @Test
    @DisplayName("R-15: a click exactly 30 days old is still accepted")
    void clickExactly30DaysOldIsAccepted() {
        when(conversionRepository.findByAdvertiserIdAndOrderId(ADVERTISER_ID, ORDER_ID))
                .thenReturn(Optional.empty(), Optional.of(conversion(ConversionType.SALE, null)));
        when(clickRepository.findByClickId(CLICK_UUID)).thenReturn(Optional.of(click(NOW.minus(Duration.ofDays(30)))));
        when(offerApi.getCampaignById(CAMPAIGN_ID)).thenReturn(campaign(PayoutModel.CPA_FIXED, CampaignStatus.ACTIVE, ADVERTISER_ID));
        insertReturns(1, conversion(ConversionType.SALE, null));
        when(clickRepository.findById(CLICK_DB_ID)).thenReturn(Optional.of(click(NOW.minus(Duration.ofDays(30)))));

        assertThat(service.declare(ADVERTISER_ID, request(ConversionType.SALE, null)).created()).isTrue();
    }

    @Test
    @DisplayName("R-16 / S-20: SIGNUP on a CPA campaign - 409")
    void signupOnCpaRejected() {
        validClickOn(campaign(PayoutModel.CPA_FIXED, CampaignStatus.ACTIVE, ADVERTISER_ID));

        assertThatThrownBy(() -> service.declare(ADVERTISER_ID, request(ConversionType.SIGNUP, null)))
                .isInstanceOf(BusinessRuleException.class);
        assertNothingInserted();
    }

    @Test
    @DisplayName("R-16: SALE on a CPL campaign - 409")
    void saleOnCplRejected() {
        validClickOn(campaign(PayoutModel.CPL, CampaignStatus.ACTIVE, ADVERTISER_ID));

        assertThatThrownBy(() -> service.declare(ADVERTISER_ID, request(ConversionType.SALE, null)))
                .isInstanceOf(BusinessRuleException.class);
        assertNothingInserted();
    }

    @Test
    @DisplayName("R-16: any postback on a CPC campaign - 409")
    void anyPostbackOnCpcRejected() {
        validClickOn(campaign(PayoutModel.CPC, CampaignStatus.ACTIVE, ADVERTISER_ID));

        assertThatThrownBy(() -> service.declare(ADVERTISER_ID, request(ConversionType.SALE, null)))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("CPC");
        assertNothingInserted();
    }

    @Test
    @DisplayName("R-17: campaign not ACTIVE - 409")
    void campaignNotActiveRejected() {
        validClickOn(campaign(PayoutModel.CPA_FIXED, CampaignStatus.PAUSED, ADVERTISER_ID));

        assertThatThrownBy(() -> service.declare(ADVERTISER_ID, request(ConversionType.SALE, null)))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("ACTIVE");
        assertNothingInserted();
    }

    @Test
    @DisplayName("R-18: CPA_PERCENT without amount - 400")
    void cpaPercentWithoutAmountRejected() {
        validClickOn(campaign(PayoutModel.CPA_PERCENT, CampaignStatus.ACTIVE, ADVERTISER_ID));

        assertThatThrownBy(() -> service.declare(ADVERTISER_ID, request(ConversionType.SALE, null)))
                .isInstanceOf(InvalidRequestException.class);
        assertNothingInserted();
    }

    @Test
    @DisplayName("R-20: new conversion reserves budget and creates one EN_ATTENTE commission")
    void newConversionCreatesEnAttenteCommission() {
        CampaignDto dto = campaign(PayoutModel.CPA_FIXED, CampaignStatus.ACTIVE, ADVERTISER_ID);
        validClickOn(dto);
        insertReturns(1, conversion(ConversionType.SALE, null));

        service.declare(ADVERTISER_ID, request(ConversionType.SALE, null));

        ArgumentCaptor<Commission> captor = ArgumentCaptor.forClass(Commission.class);
        verify(commissionRepository).save(captor.capture());
        Commission saved = captor.getValue();
        assertThat(saved.getStatus()).isEqualTo(CommissionStatus.EN_ATTENTE);
        assertThat(saved.getAmount()).isEqualByComparingTo("50.00");
        assertThat(saved.getConversionId()).isEqualTo(500L);
        assertThat(saved.getPublisherId()).isEqualTo(10L);
    }

    @Test
    @DisplayName("R-24: insufficient budget on postback throws 409 BusinessRuleException and saves no commission")
    void insufficientBudgetThrows409() {
        CampaignDto dto = campaign(PayoutModel.CPA_FIXED, CampaignStatus.ACTIVE, ADVERTISER_ID);
        validClickOn(dto);
        when(conversionRepository.insertIfAbsent(anyLong(), anyLong(), anyString(), anyString(), any(), any()))
                .thenReturn(1);
        when(conversionRepository.findByAdvertiserIdAndOrderId(ADVERTISER_ID, ORDER_ID))
                .thenReturn(Optional.empty(), Optional.of(conversion(ConversionType.SALE, null)));
        when(budgetService.calculateCommissionAmount(dto, null)).thenReturn(new BigDecimal("50.00"));
        when(budgetService.tryReserve(dto, new BigDecimal("50.00"))).thenReturn(false);

        assertThatThrownBy(() -> service.declare(ADVERTISER_ID, request(ConversionType.SALE, null)))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("budget");
        verify(commissionRepository, never()).save(any());
    }

    @Test
    @DisplayName("US1: custom attributionWindow from AffiliateProperties overrides the 30-day default")
    void customAttributionWindowIsApplied() {
        AffiliateProperties customProps = new AffiliateProperties(
                "http://localhost:8081",
                "test-secret",
                Duration.ofDays(7),
                Duration.ofMinutes(10),
                new AffiliateProperties.Postback(new AffiliateProperties.Postback.RateLimit(60))
        );
        ConversionService customService = new ConversionService(
                conversionRepository, clickRepository, participationRepository,
                commissionRepository, budgetService, offerApi, customProps, affiliateMetrics,
                ObservationRegistry.NOOP, Clock.fixed(NOW, ZoneOffset.UTC));

        when(conversionRepository.findByAdvertiserIdAndOrderId(ADVERTISER_ID, ORDER_ID)).thenReturn(Optional.empty());
        when(clickRepository.findByClickId(CLICK_UUID))
                .thenReturn(Optional.of(click(NOW.minus(Duration.ofDays(8)))));
        when(offerApi.getCampaignById(CAMPAIGN_ID))
                .thenReturn(campaign(PayoutModel.CPA_FIXED, CampaignStatus.ACTIVE, ADVERTISER_ID));

        assertThatThrownBy(() -> customService.declare(ADVERTISER_ID, request(ConversionType.SALE, null)))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("7 days");
        assertNothingInserted();
    }

    @Test
    @DisplayName("US2: postback lifecycle emits structured key-value events for accepted, duplicate, and rejected cases")
    void logsStructuredEventsForPostbackLifecycle() {
        Logger logger = (Logger) LoggerFactory.getLogger(ConversionService.class);
        ListAppender<ILoggingEvent> logs = new ListAppender<>();
        logs.start();
        logger.addAppender(logs);
        try {
            // 1. Rejected (CPC campaign does not accept postbacks)
            validClickOn(campaign(PayoutModel.CPC, CampaignStatus.ACTIVE, ADVERTISER_ID));
            assertThatThrownBy(() -> service.declare(ADVERTISER_ID, request(ConversionType.SALE, null)))
                    .isInstanceOf(BusinessRuleException.class);

            // 2. Duplicate replay
            Conversion existing = conversion(ConversionType.SALE, null);
            when(conversionRepository.findByAdvertiserIdAndOrderId(ADVERTISER_ID, ORDER_ID))
                    .thenReturn(Optional.of(existing));
            when(clickRepository.findById(CLICK_DB_ID)).thenReturn(Optional.of(click(NOW.minus(Duration.ofHours(1)))));
            service.declare(ADVERTISER_ID, request(ConversionType.SALE, null));

            // 3. Accepted + commission created
            validClickOn(campaign(PayoutModel.CPA_FIXED, CampaignStatus.ACTIVE, ADVERTISER_ID));
            insertReturns(1, conversion(ConversionType.SALE, null));
            service.declare(ADVERTISER_ID, request(ConversionType.SALE, null));

            var pairs = logs.list.stream()
                    .filter(e -> e.getKeyValuePairs() != null)
                    .flatMap(e -> e.getKeyValuePairs().stream())
                    .toList();

            assertThat(pairs).anyMatch(kv -> "event".equals(kv.key) && "postback.received".equals(kv.value));
            assertThat(pairs).anyMatch(kv -> "reason".equals(kv.key) && "payout_model_mismatch".equals(kv.value));
            assertThat(pairs).anyMatch(kv -> "event".equals(kv.key) && "postback.duplicate".equals(kv.value));
            assertThat(pairs).anyMatch(kv -> "event".equals(kv.key) && "postback.accepted".equals(kv.value));
            assertThat(pairs).anyMatch(kv -> "event".equals(kv.key) && "commission.created".equals(kv.value));

            assertThat(meterRegistry.get("affiliate.postbacks")
                    .tag("resultat", "refuse").tag("raison", "TYPE_INCOMPATIBLE").timer().count()).isEqualTo(1L);
            assertThat(meterRegistry.get("affiliate.postbacks")
                    .tag("resultat", "doublon").tag("raison", "AUCUNE").timer().count()).isEqualTo(1L);
            assertThat(meterRegistry.get("affiliate.postbacks")
                    .tag("resultat", "accepte").tag("raison", "AUCUNE").timer().count()).isEqualTo(1L);
            assertThat(meterRegistry.get("affiliate.commissions")
                    .tag("modele", "CPA").counter().count()).isEqualTo(1.0);
        } finally {
            logger.detachAppender(logs);
        }
    }

    @Test
    @DisplayName("US5: postback processing creates an Observation with order.id, click.id, and outcome tags")
    void postbackCreatesObservationSpanWithExpectedKeys() {
        java.util.List<Observation.Context> recorded = new java.util.ArrayList<>();
        ObservationRegistry registry = ObservationRegistry.create();
        registry.observationConfig().observationHandler(new ObservationHandler<>() {
            @Override
            public boolean supportsContext(Observation.Context context) {
                return true;
            }

            @Override
            public void onStop(Observation.Context context) {
                recorded.add(context);
            }
        });

        ConversionService observedService = new ConversionService(
                conversionRepository, clickRepository, participationRepository,
                commissionRepository, budgetService, offerApi, PROPERTIES, affiliateMetrics,
                registry, Clock.fixed(NOW, ZoneOffset.UTC));

        validClickOn(campaign(PayoutModel.CPA_FIXED, CampaignStatus.ACTIVE, ADVERTISER_ID));
        insertReturns(1, conversion(ConversionType.SALE, null));

        observedService.declare(ADVERTISER_ID, request(ConversionType.SALE, null));

        assertThat(recorded).hasSize(1);
        Observation.Context ctx = recorded.get(0);
        assertThat(ctx.getName()).isEqualTo("affiliate.postback.process");
        assertThat(ctx.getLowCardinalityKeyValue("postback.resultat").getValue()).isEqualTo("accepte");
        assertThat(ctx.getHighCardinalityKeyValue("order.id").getValue()).isEqualTo(ORDER_ID);
        assertThat(ctx.getHighCardinalityKeyValue("click.id").getValue()).isEqualTo(CLICK_UUID.toString());
    }
}
