package ma.youcode.affiliatelink.affiliate.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * Budget ledger row for one campaign (ADR-0001).
 * Locked with PESSIMISTIC_WRITE on every reservation or release so committed never exceeds total_budget (R-23).
 */
@Entity
@Table(name = "affiliate_campaign_budgets")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CampaignBudget {

    @Id
    @Column(name = "campaign_id", nullable = false, updatable = false)
    private Long campaignId;

    @Column(name = "total_budget", nullable = false, updatable = false, precision = 12, scale = 2)
    private BigDecimal totalBudget;

    @Column(name = "committed", nullable = false, precision = 12, scale = 2)
    private BigDecimal committed;

    @Column(name = "exhausted", nullable = false)
    private boolean exhausted;

    public CampaignBudget(Long campaignId, BigDecimal totalBudget) {
        this.campaignId = campaignId;
        this.totalBudget = totalBudget;
        this.committed = BigDecimal.ZERO;
        this.exhausted = false;
    }

    public BigDecimal remaining() {
        return totalBudget.subtract(committed);
    }

    public boolean canReserve(BigDecimal amount) {
        return committed.add(amount).compareTo(totalBudget) <= 0;
    }

    public void addCommitted(BigDecimal amount) {
        this.committed = this.committed.add(amount);
    }

    public void releaseCommitted(BigDecimal amount) {
        this.committed = this.committed.subtract(amount).max(BigDecimal.ZERO);
    }

    public void markExhausted() {
        this.exhausted = true;
    }
}
