package ma.youcode.affiliatelink.offer.service;

import lombok.RequiredArgsConstructor;
import ma.youcode.affiliatelink.common.exception.ResourceNotFoundException;
import ma.youcode.affiliatelink.offer.api.CampaignDto;
import ma.youcode.affiliatelink.offer.api.CampaignStatus;
import ma.youcode.affiliatelink.offer.api.OfferApi;
import ma.youcode.affiliatelink.offer.mapper.CampaignMapper;
import ma.youcode.affiliatelink.offer.repository.CampaignRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OfferApiImpl implements OfferApi {

    private final CampaignRepository campaignRepository;
    private final CampaignMapper campaignMapper;

    @Override
    public CampaignDto getCampaignById(Long id) {
        return campaignRepository.findById(id)
            .map(campaignMapper::toDto)
            .orElseThrow(() -> new ResourceNotFoundException("Campaign not found with id: " + id));
    }

    @Override
    public boolean isCampaignActive(Long id) {
        return campaignRepository.findById(id)
            .map(campaign -> campaign.getStatus() == CampaignStatus.ACTIVE)
            .orElse(false);
    }

    @Override
    public Page<CampaignDto> getCampaignsByAdvertiser(Long advertiserId, Pageable pageable) {
        return campaignRepository.findByOffreAdvertiserId(advertiserId, pageable)
            .map(campaignMapper::toDto);
    }

    @Override
    public Map<Long, CampaignDto> getCampaignsByIds(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Map.of();
        }
        return campaignRepository.findAllById(ids).stream()
            .map(campaignMapper::toDto)
            .collect(Collectors.toMap(CampaignDto::id, Function.identity()));
    }
}
