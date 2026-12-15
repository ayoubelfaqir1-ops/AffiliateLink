package ma.youcode.affiliatelink.affiliate.repository;

import jakarta.persistence.LockModeType;
import ma.youcode.affiliatelink.affiliate.entity.CampaignBudget;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Optional;

public interface CampaignBudgetRepository extends JpaRepository<CampaignBudget, Long> {

    /**
     * Initializes the ledger row on first use without racing (ADR-0001).
     */
    @Transactional
    @Modifying
    @Query(value = """
            INSERT INTO affiliate_campaign_budgets (campaign_id, total_budget)
            VALUES (:campaignId, CAST(:totalBudget AS NUMERIC(12,2)))
            ON CONFLICT (campaign_id) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("campaignId") Long campaignId, @Param("totalBudget") BigDecimal totalBudget);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT b FROM CampaignBudget b WHERE b.campaignId = :campaignId")
    Optional<CampaignBudget> findByCampaignIdForUpdate(@Param("campaignId") Long campaignId);
}
