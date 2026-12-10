package ma.youcode.affiliatelink.affiliate.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

/**
 * A tracked visitor click on an affiliate link (/r/{code}).
 * Stores only an HMAC-SHA256 hash of the visitor IP (never plaintext, R-09).
 */
@Entity
@Table(name = "affiliate_clicks")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Click {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "click_id", nullable = false, unique = true)
    private UUID clickId;

    @Column(name = "participation_id", nullable = false)
    private Long participationId;

    @Column(name = "campaign_id", nullable = false)
    private Long campaignId;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "ip_hash", nullable = false, length = 64, columnDefinition = "CHAR(64)")
    private String ipHash;

    @Column(name = "billable", nullable = false)
    private boolean billable;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public Click(
            UUID clickId,
            Long participationId,
            Long campaignId,
            String ipHash,
            boolean billable,
            Instant createdAt
    ) {
        this.clickId = clickId;
        this.participationId = participationId;
        this.campaignId = campaignId;
        this.ipHash = ipHash;
        this.billable = billable;
        this.createdAt = createdAt;
    }
}
