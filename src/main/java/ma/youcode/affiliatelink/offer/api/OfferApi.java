package ma.youcode.affiliatelink.offer.api;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface OfferApi {
    CampaignDto getCampaignById(Long id);
    boolean isCampaignActive(Long id);
    Page<CampaignDto> getCampaignsByAdvertiser(Long advertiserId, Pageable pageable);
}
