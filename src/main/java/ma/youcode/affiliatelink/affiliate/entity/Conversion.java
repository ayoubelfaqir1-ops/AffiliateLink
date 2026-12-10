package ma.youcode.affiliatelink.affiliate.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * A sale or signup declared by an advertiser through a postback (US3), attributed to one click.
 * Table affiliate_conversions (V7): UNIQUE (advertiser_id, order_id) is what makes the postback idempotent (R-12).
 * clickId is the internal id of the click (affiliate_clicks.id), not the public UUID.
 */
@Entity
@Table(name = "affiliate_conversions")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Conversion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "click_id", nullable = false, updatable = false)
    private Long clickId;

    @Column(name = "advertiser_id", nullable = false, updatable = false)
    private Long advertiserId;

    @Column(name = "order_id", nullable = false, updatable = false, length = 120)
    private String orderId;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, updatable = false, length = 20)
    private ConversionType type;

    /** Optional: only CPA_PERCENT needs it (R-18). */
    @Column(name = "amount", updatable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public Conversion(Long clickId, Long advertiserId, String orderId,
                      ConversionType type, BigDecimal amount, Instant createdAt) {
        this.clickId = clickId;
        this.advertiserId = advertiserId;
        this.orderId = orderId;
        this.type = type;
        this.amount = amount;
        this.createdAt = createdAt;
    }
}
