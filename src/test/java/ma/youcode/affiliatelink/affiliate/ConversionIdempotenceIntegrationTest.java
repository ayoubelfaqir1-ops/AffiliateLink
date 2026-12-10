package ma.youcode.affiliatelink.affiliate;

import ma.youcode.affiliatelink.affiliate.entity.Click;
import ma.youcode.affiliatelink.affiliate.entity.Conversion;
import ma.youcode.affiliatelink.affiliate.entity.Participation;
import ma.youcode.affiliatelink.affiliate.repository.ClickRepository;
import ma.youcode.affiliatelink.affiliate.repository.ConversionRepository;
import ma.youcode.affiliatelink.affiliate.repository.ParticipationRepository;
import ma.youcode.affiliatelink.support.AbstractPostgresContainerTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * R-12 / ADR-0003 on real PostgreSQL: the native INSERT ... ON CONFLICT DO NOTHING inserts once,
 * also when identical postbacks arrive at the same time. Not @Transactional on purpose:
 * each insert must commit in its own transaction, like real concurrent requests.
 */
@SpringBootTest
@DisplayName("Affiliate Module: Conversion idempotence on PostgreSQL (R-12)")
class ConversionIdempotenceIntegrationTest extends AbstractPostgresContainerTest {

    private static final Long ADVERTISER_ID = 20L;

    @Autowired private ParticipationRepository participationRepository;
    @Autowired private ClickRepository clickRepository;
    @Autowired private ConversionRepository conversionRepository;

    private Long clickDbId;

    @BeforeEach
    void createClick() {
        long publisherId = ThreadLocalRandom.current().nextLong(1_000_000, 9_000_000);
        Participation participation = participationRepository.save(new Participation(
                publisherId, 7L, ADVERTISER_ID, "it" + UUID.randomUUID().toString().substring(0, 8), Instant.now()));
        Click click = clickRepository.save(new Click(
                UUID.randomUUID(), participation.getId(), 7L, "c".repeat(64), true, Instant.now()));
        clickDbId = click.getId();
    }

    private static String newOrderId() {
        return "IT-" + UUID.randomUUID();
    }

    @Test
    @DisplayName("Second insert of the same (advertiser, orderId) returns 0 and keeps one row; null amount is accepted")
    void sequentialDuplicateInsertsOnce() {
        String orderId = newOrderId();

        int first = conversionRepository.insertIfAbsent(clickDbId, ADVERTISER_ID, orderId, "SALE", null, Instant.now());
        int second = conversionRepository.insertIfAbsent(clickDbId, ADVERTISER_ID, orderId, "SALE", null, Instant.now());

        assertThat(first).isEqualTo(1);
        assertThat(second).isZero();
        Conversion saved = conversionRepository.findByAdvertiserIdAndOrderId(ADVERTISER_ID, orderId).orElseThrow();
        assertThat(saved.getAmount()).isNull();
    }

    @Test
    @DisplayName("Amount is stored with scale 2")
    void amountIsStored() {
        String orderId = newOrderId();

        conversionRepository.insertIfAbsent(clickDbId, ADVERTISER_ID, orderId, "SALE", new BigDecimal("120.5"), Instant.now());

        assertThat(conversionRepository.findByAdvertiserIdAndOrderId(ADVERTISER_ID, orderId).orElseThrow().getAmount())
                .isEqualByComparingTo("120.50");
    }

    @Test
    @DisplayName("8 identical postbacks at the same time - exactly one row inserted, no exception")
    void concurrentDuplicatesInsertOnce() throws Exception {
        String orderId = newOrderId();
        int threads = 8;
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            List<Future<Integer>> results = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                Callable<Integer> task = () -> {
                    start.await();
                    return conversionRepository.insertIfAbsent(clickDbId, ADVERTISER_ID, orderId, "SALE", null, Instant.now());
                };
                results.add(pool.submit(task));
            }
            start.countDown();

            int inserted = 0;
            for (Future<Integer> result : results) {
                inserted += result.get();
            }
            assertThat(inserted).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }
}
