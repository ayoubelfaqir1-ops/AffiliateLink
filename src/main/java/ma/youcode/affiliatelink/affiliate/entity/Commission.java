package ma.youcode.affiliatelink.affiliate.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Money owed to a publisher for a billable CPC click (clickId set) or a CPL/CPA conversion (conversionId set).
 * Always starts in EN_ATTENTE (R-22).
 */
@Entity
@Table(name = "affiliate_commissions")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Commission {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "participation_id", nullable = false, updatable = false)
    private Long participationId;

    @Column(name = "publisher_id", nullable = false, updatable = false)
    private Long publisherId;

    @Column(name = "campaign_id", nullable = false, updatable = false)
    private Long campaignId;

    @Column(name = "advertiser_id", nullable = false, updatable = false)
    private Long advertiserId;

    @Column(name = "click_id", updatable = false)
    private Long clickId;

    @Column(name = "conversion_id", updatable = false, unique = true)
    private Long conversionId;

    @Column(name = "amount", nullable = false, updatable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private CommissionStatus status;

    @Column(name = "motif", length = 255)
    private String motif;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    private Commission(Long participationId, Long publisherId, Long campaignId, Long advertiserId,
                       Long clickId, Long conversionId, BigDecimal amount, Instant createdAt) {
        this.participationId = participationId;
        this.publisherId = publisherId;
        this.campaignId = campaignId;
        this.advertiserId = advertiserId;
        this.clickId = clickId;
        this.conversionId = conversionId;
        this.amount = amount;
        this.status = CommissionStatus.EN_ATTENTE;
        this.createdAt = createdAt;
    }

    public static Commission forClick(Long participationId, Long publisherId, Long campaignId,
                                      Long advertiserId, Long clickId, BigDecimal amount, Instant createdAt) {
        return new Commission(participationId, publisherId, campaignId, advertiserId,
                clickId, null, amount, createdAt);
    }

    public static Commission forConversion(Long participationId, Long publisherId, Long campaignId,
                                           Long advertiserId, Long conversionId, BigDecimal amount, Instant createdAt) {
        return new Commission(participationId, publisherId, campaignId, advertiserId,
                null, conversionId, amount, createdAt);
    }

    public boolean isPending() {
        return this.status == CommissionStatus.EN_ATTENTE;
    }

    public void validate() {
        this.status = CommissionStatus.VALIDEE;
    }

    public void refuse(String motif) {
        this.status = CommissionStatus.REFUSEE;
        this.motif = motif;
    }
}
