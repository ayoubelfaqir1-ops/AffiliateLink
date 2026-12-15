package ma.youcode.affiliatelink.affiliate;

import ma.youcode.affiliatelink.affiliate.dto.CommissionDecision;
import ma.youcode.affiliatelink.affiliate.dto.CommissionDecisionRequest;
import ma.youcode.affiliatelink.affiliate.dto.PostbackRequest;
import ma.youcode.affiliatelink.affiliate.entity.CampaignBudget;
import ma.youcode.affiliatelink.affiliate.entity.Click;
import ma.youcode.affiliatelink.affiliate.entity.Commission;
import ma.youcode.affiliatelink.affiliate.entity.CommissionStatus;
import ma.youcode.affiliatelink.affiliate.entity.ConversionType;
import ma.youcode.affiliatelink.affiliate.entity.Participation;
import ma.youcode.affiliatelink.affiliate.repository.CampaignBudgetRepository;
import ma.youcode.affiliatelink.affiliate.repository.ClickRepository;
import ma.youcode.affiliatelink.affiliate.repository.CommissionRepository;
import ma.youcode.affiliatelink.affiliate.repository.ParticipationRepository;
import ma.youcode.affiliatelink.affiliate.service.CommissionService;
import ma.youcode.affiliatelink.affiliate.service.ConversionService;
import ma.youcode.affiliatelink.affiliate.service.PostbackResult;
import ma.youcode.affiliatelink.common.exception.BusinessRuleException;
import ma.youcode.affiliatelink.offer.api.CampaignDto;
import ma.youcode.affiliatelink.offer.api.CampaignStatus;
import ma.youcode.affiliatelink.offer.api.OfferApi;
import ma.youcode.affiliatelink.offer.api.PayoutModel;
import ma.youcode.affiliatelink.support.AbstractPostgresContainerTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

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
 * R-26 / R-29 on real PostgreSQL: verifies budget release on refusal and @Version concurrency protection.
 */
@SpringBootTest
@DisplayName("Affiliate Module: Commission Decision & @Version Concurrency on PostgreSQL (US5)")
class CommissionConcurrencyIntegrationTest extends AbstractPostgresContainerTest {

    @Autowired private ParticipationRepository participationRepository;
    @Autowired private ClickRepository clickRepository;
    @Autowired private CampaignBudgetRepository campaignBudgetRepository;
    @Autowired private CommissionRepository commissionRepository;
    @Autowired private ConversionService conversionService;
    @Autowired private CommissionService commissionService;

    @MockitoBean
    private OfferApi offerApi;

    private static CampaignDto activeCampaign(Long campaignId, Long advertiserId) {
        LocalDate today = LocalDate.now();
        return new CampaignDto(
                campaignId, 1L, advertiserId, "https://brand.example.com/product", "Campaign " + campaignId,
                today.minusDays(1), today.plusDays(30),
                new BigDecimal("1000.00"), PayoutModel.CPA_FIXED, new BigDecimal("50.00"), CampaignStatus.ACTIVE
        );
    }

    @Test
    @DisplayName("R-29: refusing a commission releases its amount back to the campaign budget")
    void refuseReleasesBudgetInSameTransaction() {
        long campaignId = ThreadLocalRandom.current().nextLong(100_000, 999_999);
        long advertiserId = ThreadLocalRandom.current().nextLong(100_000, 999_999);
        long publisherId = ThreadLocalRandom.current().nextLong(100_000, 999_999);

        when(offerApi.getCampaignById(campaignId)).thenReturn(activeCampaign(campaignId, advertiserId));
        Participation participation = participationRepository.save(new Participation(
                publisherId, campaignId, advertiserId, "r" + UUID.randomUUID().toString().substring(0, 9), Instant.now()));
        UUID clickUuid = UUID.randomUUID();
        clickRepository.save(new Click(clickUuid, participation.getId(), campaignId, "a".repeat(64), true, Instant.now()));

        PostbackResult postback = conversionService.declare(
                advertiserId, new PostbackRequest(clickUuid, "CMD-REF-" + UUID.randomUUID(), ConversionType.SALE, null));
        Commission commission = commissionRepository.findAll().stream()
                .filter(c -> postback.conversion().id().equals(c.getConversionId()))
                .findFirst()
                .orElseThrow();

        assertThat(campaignBudgetRepository.findById(campaignId).orElseThrow().getCommitted())
                .isEqualByComparingTo("50.00");

        commissionService.decide(
                advertiserId, commission.getId(), new CommissionDecisionRequest(CommissionDecision.REFUSER, "commande annulée"));

        CampaignBudget budget = campaignBudgetRepository.findById(campaignId).orElseThrow();
        assertThat(budget.getCommitted()).isEqualByComparingTo("0.00");
        assertThat(commissionRepository.sumCommittedByCampaignId(campaignId)).isEqualByComparingTo("0.00");
        assertThat(commissionRepository.findById(commission.getId()).orElseThrow().getStatus())
                .isEqualTo(CommissionStatus.REFUSEE);
    }

    @Test
    @DisplayName("R-26: two concurrent decisions on the same commission -> one wins, one fails (409), budget released at most once")
    void concurrentDecisionsOnlyOneWins() throws Exception {
        long campaignId = ThreadLocalRandom.current().nextLong(100_000, 999_999);
        long advertiserId = ThreadLocalRandom.current().nextLong(100_000, 999_999);
        long publisherId = ThreadLocalRandom.current().nextLong(100_000, 999_999);

        when(offerApi.getCampaignById(campaignId)).thenReturn(activeCampaign(campaignId, advertiserId));
        Participation participation = participationRepository.save(new Participation(
                publisherId, campaignId, advertiserId, "v" + UUID.randomUUID().toString().substring(0, 9), Instant.now()));
        UUID clickUuid = UUID.randomUUID();
        clickRepository.save(new Click(clickUuid, participation.getId(), campaignId, "a".repeat(64), true, Instant.now()));

        PostbackResult postback = conversionService.declare(
                advertiserId, new PostbackRequest(clickUuid, "CMD-CONC-" + UUID.randomUUID(), ConversionType.SALE, null));
        Long commissionId = commissionRepository.findAll().stream()
                .filter(c -> postback.conversion().id().equals(c.getConversionId()))
                .findFirst()
                .orElseThrow()
                .getId();

        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Callable<Boolean>> tasks = List.of(
                    () -> {
                        start.await();
                        commissionService.decide(advertiserId, commissionId,
                                new CommissionDecisionRequest(CommissionDecision.REFUSER, "annulée"));
                        return true;
                    },
                    () -> {
                        start.await();
                        commissionService.decide(advertiserId, commissionId,
                                new CommissionDecisionRequest(CommissionDecision.REFUSER, "doublon"));
                        return true;
                    }
            );
            List<Future<Boolean>> futures = new ArrayList<>();
            for (Callable<Boolean> task : tasks) {
                futures.add(pool.submit(task));
            }
            start.countDown();

            int successes = 0;
            int conflicts = 0;
            for (Future<Boolean> future : futures) {
                try {
                    if (future.get()) {
                        successes++;
                    }
                } catch (ExecutionException e) {
                    Throwable cause = e.getCause();
                    if (cause instanceof BusinessRuleException || cause instanceof OptimisticLockingFailureException) {
                        conflicts++;
                    } else {
                        throw e;
                    }
                }
            }

            assertThat(successes).isEqualTo(1);
            assertThat(conflicts).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }

        // Invariant: committed was 50.00, released ONCE -> 0.00 (never negative or double-released)
        assertThat(campaignBudgetRepository.findById(campaignId).orElseThrow().getCommitted())
                .isEqualByComparingTo("0.00");
        assertThat(commissionRepository.sumCommittedByCampaignId(campaignId)).isEqualByComparingTo("0.00");
    }
}
