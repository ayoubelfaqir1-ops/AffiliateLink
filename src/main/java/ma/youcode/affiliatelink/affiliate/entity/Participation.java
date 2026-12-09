package ma.youcode.affiliatelink.affiliate.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * A publisher's membership in one campaign. Owns the unique link code (/r/{code}).
 * Cross-module ids (publisher, campaign, advertiser) are plain Long values: no JPA link to other modules.
 */
@Entity
@Table(name = "affiliate_participations")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Participation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "publisher_id", nullable = false)
    private Long publisherId;

    @Column(name = "campaign_id", nullable = false)
    private Long campaignId;

    @Column(name = "advertiser_id", nullable = false)
    private Long advertiserId;

    @Column(name = "code", nullable = false, unique = true, length = 64)
    private String code;

    @Column(name = "active", nullable = false)
    private boolean active;

    @Column(name = "joined_at", nullable = false, updatable = false)
    private Instant joinedAt;

    public Participation(Long publisherId, Long campaignId, Long advertiserId, String code, Instant joinedAt) {
        this.publisherId = publisherId;
        this.campaignId = campaignId;
        this.advertiserId = advertiserId;
        this.code = code;
        this.joinedAt = joinedAt;
        this.active = true;
    }

    public void deactivate() {
        this.active = false;
    }

    public void reactivate() {
        this.active = true;
    }
}
