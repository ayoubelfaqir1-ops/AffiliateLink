package ma.youcode.affiliatelink.affiliate.dto;

import ma.youcode.affiliatelink.affiliate.entity.Participation;

import java.time.Instant;

public record ParticipationResponse(
        Long id,
        Long campaignId,
        String code,
        String affiliateLink,
        boolean active,
        Instant joinedAt
) {
    /** affiliateLink is derived (base URL + "/r/" + code), never stored. */
    public static ParticipationResponse from(Participation participation, String publicBaseUrl) {
        return new ParticipationResponse(
                participation.getId(),
                participation.getCampaignId(),
                participation.getCode(),
                publicBaseUrl + "/r/" + participation.getCode(),
                participation.isActive(),
                participation.getJoinedAt()
        );
    }
}
