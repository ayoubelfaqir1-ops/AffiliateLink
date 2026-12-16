package ma.youcode.affiliatelink.affiliate.repository;

import ma.youcode.affiliatelink.affiliate.entity.Click;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ClickRepository extends JpaRepository<Click, Long> {

    Optional<Click> findByClickId(UUID clickId);

    boolean existsByParticipationIdAndIpHashAndBillableTrueAndCreatedAtAfter(
            Long participationId,
            String ipHash,
            Instant since
    );

    interface ClickStatsProjection {
        Long getGroupId();
        long getTotalClicks();
        long getBillableClicks();
    }

    @Query("""
            SELECT c.participationId AS groupId,
                   COUNT(c) AS totalClicks,
                   COALESCE(SUM(CASE WHEN c.billable = true THEN 1L ELSE 0L END), 0L) AS billableClicks
            FROM Click c
            WHERE c.participationId IN :ids
            GROUP BY c.participationId
            """)
    List<ClickStatsProjection> aggregateByParticipationIds(@Param("ids") Collection<Long> ids);

    @Query("""
            SELECT c.campaignId AS groupId,
                   COUNT(c) AS totalClicks,
                   COALESCE(SUM(CASE WHEN c.billable = true THEN 1L ELSE 0L END), 0L) AS billableClicks
            FROM Click c
            WHERE c.campaignId IN :ids
            GROUP BY c.campaignId
            """)
    List<ClickStatsProjection> aggregateByCampaignIds(@Param("ids") Collection<Long> ids);
}
