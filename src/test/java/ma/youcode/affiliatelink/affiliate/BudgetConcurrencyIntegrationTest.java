package ma.youcode.affiliatelink.affiliate;

import ma.youcode.affiliatelink.affiliate.dto.PostbackRequest;
import ma.youcode.affiliatelink.affiliate.entity.CampaignBudget;
import ma.youcode.affiliatelink.affiliate.entity.Click;
import ma.youcode.affiliatelink.affiliate.entity.ConversionType;
import ma.youcode.affiliatelink.affiliate.entity.Participation;
import ma.youcode.affiliatelink.affiliate.repository.CampaignBudgetRepository;
import ma.youcode.affiliatelink.affiliate.repository.ClickRepository;
import ma.youcode.affiliatelink.affiliate.repository.CommissionRepository;
import ma.youcode.affiliatelink.affiliate.repository.ConversionRepository;
import ma.youcode.affiliatelink.affiliate.repository.ParticipationRepository;
import ma.youcode.affiliatelink.affiliate.service.ConversionService;
import ma.youcode.affiliatelink.affiliate.service.PostbackResult;
import ma.youcode.affiliatelink.affiliate.service.TrackingService;
import ma.youcode.affiliatelink.common.exception.BusinessRuleException;
import ma.youcode.affiliatelink.offer.api.BudgetEpuise;
import ma.youcode.affiliatelink.offer.api.CampaignDto;
import ma.youcode.affiliatelink.offer.api.CampaignStatus;
import ma.youcode.affiliatelink.offer.api.OfferApi;
import ma.youcode.affiliatelink.offer.api.PayoutModel;
import ma.youcode.affiliatelink.support.AbstractPostgresContainerTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * R-23 / R-24 / R-25 / ADR-0001 / T-06 on real PostgreSQL:
 * Not @Transactional on purpose so concurrent threads commit/rollback in separate transactions.
 */
@SpringBootTest
@RecordApplicationEvents
@DisplayName("Affiliate Module: Budget Concurrency & Exhaustion on PostgreSQL (US4)")
class BudgetConcurrencyIntegrationTest extends AbstractPostgresContainerTest {

    @Autowired private ParticipationRepository participationRepository;
    @Autowired private ClickRepository clickRepository;
    @Autowired private ConversionRepository conversionRepository;
    @Autowired private CampaignBudgetRepository campaignBudgetRepository;
    @Autowired private CommissionRepository commissionRepository;
    @Autowired private ConversionService conversionService;
    @Autowired private TrackingService trackingService;
    @Autowired private ApplicationEvents applicationEvents;

    @MockitoBean
    private OfferApi offerApi;

    private static CampaignDto activeCampaign(Long campaignId, Long advertiserId,
                                              PayoutModel model, String budget, String payoutValue) {
        LocalDate today = LocalDate.now();
        return new CampaignDto(
                campaignId, 1L, advertiserId, "https://brand.example.com/product", "Campaign " + campaignId,
                today.minusDays(1), today.plusDays(30),
                new BigDecimal(budget), model, new BigDecimal(payoutValue), CampaignStatus.ACTIVE
        );
    }

    @Test
    @DisplayName("R-23: two concurrent postbacks on the last 50 MAD -> one succeeds, one throws 409, committed = budget")
    void concurrentPostbacksOnLastBudgetSlice() throws Exception {
        long campaignId = ThreadLocalRandom.current().nextLong(100_000, 999_999);
        long advertiserId = ThreadLocalRandom.current().nextLong(100_000, 999_999);
        long publisherId = ThreadLocalRandom.current().nextLong(100_000, 999_999);

        when(offerApi.getCampaignById(campaignId)).thenReturn(
                activeCampaign(campaignId, advertiserId, PayoutModel.CPA_FIXED, "100.00", "50.00"));

        Participation participation = participationRepository.save(new Participation(
                publisherId, campaignId, advertiserId, "p" + UUID.randomUUID().toString().substring(0, 9), Instant.now()));
        UUID clickUuid = UUID.randomUUID();
        clickRepository.save(new Click(clickUuid, participation.getId(), campaignId, "a".repeat(64), true, Instant.now()));

        // First 50 MAD committed -> 50 MAD remaining
        String firstOrder = "CMD-INIT-" + UUID.randomUUID();
        PostbackResult initial = conversionService.declare(
                advertiserId, new PostbackRequest(clickUuid, firstOrder, ConversionType.SALE, null));
        assertThat(initial.created()).isTrue();

        // Two concurrent postbacks race for the last 50 MAD
        String orderA = "CMD-A-" + UUID.randomUUID();
        String orderB = "CMD-B-" + UUID.randomUUID();
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Callable<Boolean>> tasks = List.of(
                    () -> {
                        start.await();
                        conversionService.declare(advertiserId, new PostbackRequest(clickUuid, orderA, ConversionType.SALE, null));
                        return true;
                    },
                    () -> {
                        start.await();
                        conversionService.declare(advertiserId, new PostbackRequest(clickUuid, orderB, ConversionType.SALE, null));
                        return true;
                    }
            );
            List<Future<Boolean>> futures = new ArrayList<>();
            for (Callable<Boolean> task : tasks) {
                futures.add(pool.submit(task));
            }
            start.countDown();

            int successes = 0;
            int budgetRejections = 0;
            for (Future<Boolean> future : futures) {
                try {
                    if (future.get()) {
                        successes++;
                    }
                } catch (ExecutionException e) {
                    if (e.getCause() instanceof BusinessRuleException) {
                        budgetRejections++;
                    } else {
                        throw e;
                    }
                }
            }

            assertThat(successes).isEqualTo(1);
            assertThat(budgetRejections).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }

        CampaignBudget ledger = campaignBudgetRepository.findById(campaignId).orElseThrow();
        assertThat(ledger.getCommitted()).isEqualByComparingTo("100.00");
        assertThat(ledger.isExhausted()).isTrue();

        // Invariant: committed = SUM(EN_ATTENTE + VALIDEE)
        assertThat(commissionRepository.sumCommittedByCampaignId(campaignId)).isEqualByComparingTo("100.00");

        // R-24: loser's conversion was rolled back (only 1 of orderA / orderB exists)
        boolean orderAExists = conversionRepository.findByAdvertiserIdAndOrderId(advertiserId, orderA).isPresent();
        boolean orderBExists = conversionRepository.findByAdvertiserIdAndOrderId(advertiserId, orderB).isPresent();
        assertThat(orderAExists ^ orderBExists).isTrue();
    }

    @Test
    @DisplayName("R-25: CPC clicks publish BudgetEpuise once when remaining < payoutValue and skip commission when exhausted")
    void cpcExhaustionPublishesBudgetEpuiseOnceAndSkipsFurtherCommissions() {
        long campaignId = ThreadLocalRandom.current().nextLong(100_000, 999_999);
        long advertiserId = ThreadLocalRandom.current().nextLong(100_000, 999_999);
        long publisherId = ThreadLocalRandom.current().nextLong(100_000, 999_999);

        when(offerApi.getCampaignById(campaignId)).thenReturn(
                activeCampaign(campaignId, advertiserId, PayoutModel.CPC, "1000.00", "400.00"));

        String code = "c" + UUID.randomUUID().toString().substring(0, 9);
        participationRepository.save(new Participation(
                publisherId, campaignId, advertiserId, code, Instant.now()));

        // S-22: Visitor A billable click -> 400 committed, 600 remaining
        trackingService.trackAndResolveRedirect(code, "203.0.113.10");
        // S-23: Visitor A reclick within 10 min -> non-billable, no commission
        trackingService.trackAndResolveRedirect(code, "203.0.113.10");
        // S-24: Visitor B billable click -> 800 committed, 200 remaining (< 400) -> BudgetEpuise published once
        trackingService.trackAndResolveRedirect(code, "203.0.113.11");
        // R-24: Visitor C billable click with insufficient budget -> 302 redirect, click stored, no commission
        trackingService.trackAndResolveRedirect(code, "203.0.113.12");

        CampaignBudget ledger = campaignBudgetRepository.findById(campaignId).orElseThrow();
        assertThat(ledger.getCommitted()).isEqualByComparingTo("800.00");
        assertThat(ledger.isExhausted()).isTrue();
        assertThat(commissionRepository.sumCommittedByCampaignId(campaignId)).isEqualByComparingTo("800.00");

        long exhaustedEvents = applicationEvents.stream(BudgetEpuise.class)
                .filter(e -> e.campaignId().equals(campaignId))
                .count();
        assertThat(exhaustedEvents).isEqualTo(1);
    }
}
