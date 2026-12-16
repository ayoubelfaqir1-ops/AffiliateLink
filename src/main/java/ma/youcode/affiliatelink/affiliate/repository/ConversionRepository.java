package ma.youcode.affiliatelink.affiliate.repository;

import ma.youcode.affiliatelink.affiliate.entity.Conversion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ConversionRepository extends JpaRepository<Conversion, Long> {

    interface CountProjection {
        Long getGroupId();
        long getTotal();
    }

    /** R-12 idempotence lookup; backed by UNIQUE (advertiser_id, order_id). */
    Optional<Conversion> findByAdvertiserIdAndOrderId(Long advertiserId, String orderId);

    @Query("""
            SELECT cl.participationId AS groupId, COUNT(cv) AS total
            FROM Conversion cv
            JOIN Click cl ON cv.clickId = cl.id
            WHERE cl.participationId IN :ids
            GROUP BY cl.participationId
            """)
    List<CountProjection> countByParticipationIds(@Param("ids") Collection<Long> ids);

    @Query("""
            SELECT cl.campaignId AS groupId, COUNT(cv) AS total
            FROM Conversion cv
            JOIN Click cl ON cv.clickId = cl.id
            WHERE cl.campaignId IN :ids
            GROUP BY cl.campaignId
            """)
    List<CountProjection> countByCampaignIds(@Param("ids") Collection<Long> ids);

    /**
     * Inserts the conversion unless (advertiser_id, order_id) already exists; returns 1 if inserted, 0 if not.
     * Why not catch DataIntegrityViolationException: PostgreSQL aborts the whole transaction after a constraint
     * violation, so the service could no longer re-read the winner nor (in US4) keep the budget reservation.
     * ON CONFLICT DO NOTHING lets two concurrent identical postbacks both finish normally: one inserts, one gets 0.
     */
    @Transactional
    @Modifying
    @Query(value = """
            INSERT INTO affiliate_conversions (click_id, advertiser_id, order_id, type, amount, created_at)
            VALUES (:clickId, :advertiserId, :orderId, :conversionType, CAST(:amount AS NUMERIC(12,2)), :createdAt)
            ON CONFLICT (advertiser_id, order_id) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("clickId") Long clickId,
                       @Param("advertiserId") Long advertiserId,
                       @Param("orderId") String orderId,
                       @Param("conversionType") String conversionType,
                       @Param("amount") BigDecimal amount,
                       @Param("createdAt") Instant createdAt);
}
