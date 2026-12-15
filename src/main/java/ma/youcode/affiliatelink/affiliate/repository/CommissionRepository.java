package ma.youcode.affiliatelink.affiliate.repository;

import ma.youcode.affiliatelink.affiliate.entity.Commission;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;

public interface CommissionRepository extends JpaRepository<Commission, Long> {

    @Query("""
            SELECT COALESCE(SUM(c.amount), 0)
            FROM Commission c
            WHERE c.campaignId = :campaignId
              AND c.status IN (ma.youcode.affiliatelink.affiliate.entity.CommissionStatus.EN_ATTENTE,
                               ma.youcode.affiliatelink.affiliate.entity.CommissionStatus.VALIDEE)
            """)
    BigDecimal sumCommittedByCampaignId(@Param("campaignId") Long campaignId);
}
