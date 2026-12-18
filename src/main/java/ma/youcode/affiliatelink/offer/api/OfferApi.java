package ma.youcode.affiliatelink.offer.api;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.Collection;
import java.util.Map;

public interface OfferApi {
    CampaignDto getCampaignById(Long id);
    boolean isCampaignActive(Long id);
    Page<CampaignDto> getCampaignsByAdvertiser(Long advertiserId, Pageable pageable);
    Map<Long, CampaignDto> getCampaignsByIds(Collection<Long> ids);
}
