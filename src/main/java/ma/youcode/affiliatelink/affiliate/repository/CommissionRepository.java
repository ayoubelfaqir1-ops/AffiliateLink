package ma.youcode.affiliatelink.affiliate.repository;

import ma.youcode.affiliatelink.affiliate.entity.Commission;
import ma.youcode.affiliatelink.affiliate.entity.CommissionStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;

public interface CommissionRepository extends JpaRepository<Commission, Long> {

    interface EarningsProjection {
        Long getGroupId();
        CommissionStatus getStatus();
        BigDecimal getTotalAmount();
    }

    @Query("""
            SELECT COALESCE(SUM(c.amount), 0)
            FROM Commission c
            WHERE c.campaignId = :campaignId
              AND c.status IN (ma.youcode.affiliatelink.affiliate.entity.CommissionStatus.EN_ATTENTE,
                               ma.youcode.affiliatelink.affiliate.entity.CommissionStatus.VALIDEE)
            """)
    BigDecimal sumCommittedByCampaignId(@Param("campaignId") Long campaignId);

    @Query("""
            SELECT c.participationId AS groupId, c.status AS status, COALESCE(SUM(c.amount), 0) AS totalAmount
            FROM Commission c
            WHERE c.participationId IN :ids
              AND c.status IN (ma.youcode.affiliatelink.affiliate.entity.CommissionStatus.EN_ATTENTE,
                               ma.youcode.affiliatelink.affiliate.entity.CommissionStatus.VALIDEE)
            GROUP BY c.participationId, c.status
            """)
    List<EarningsProjection> sumEarningsByParticipationIds(@Param("ids") Collection<Long> ids);

    @Query("""
            SELECT c.campaignId AS groupId, c.status AS status, COALESCE(SUM(c.amount), 0) AS totalAmount
            FROM Commission c
            WHERE c.campaignId IN :ids
              AND c.status IN (ma.youcode.affiliatelink.affiliate.entity.CommissionStatus.EN_ATTENTE,
                               ma.youcode.affiliatelink.affiliate.entity.CommissionStatus.VALIDEE)
            GROUP BY c.campaignId, c.status
            """)
    List<EarningsProjection> sumEarningsByCampaignIds(@Param("ids") Collection<Long> ids);

    Page<Commission> findByPublisherId(Long publisherId, Pageable pageable);

    Page<Commission> findByPublisherIdAndStatus(Long publisherId, CommissionStatus status, Pageable pageable);

    Page<Commission> findByAdvertiserId(Long advertiserId, Pageable pageable);

    Page<Commission> findByAdvertiserIdAndStatus(Long advertiserId, CommissionStatus status, Pageable pageable);
}
