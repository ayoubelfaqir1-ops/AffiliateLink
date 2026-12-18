package ma.youcode.affiliatelink.affiliate.service;

import lombok.RequiredArgsConstructor;
import ma.youcode.affiliatelink.affiliate.dto.AdvertiserDashboardRow;
import ma.youcode.affiliatelink.affiliate.dto.PublisherDashboardRow;
import ma.youcode.affiliatelink.affiliate.entity.CommissionStatus;
import ma.youcode.affiliatelink.affiliate.entity.Participation;
import ma.youcode.affiliatelink.affiliate.repository.ClickRepository;
import ma.youcode.affiliatelink.affiliate.repository.ClickRepository.ClickStatsProjection;
import ma.youcode.affiliatelink.affiliate.repository.CommissionRepository;
import ma.youcode.affiliatelink.affiliate.repository.CommissionRepository.EarningsProjection;
import ma.youcode.affiliatelink.affiliate.repository.ConversionRepository;
import ma.youcode.affiliatelink.affiliate.repository.ConversionRepository.CountProjection;
import ma.youcode.affiliatelink.affiliate.repository.ParticipationRepository;
import ma.youcode.affiliatelink.offer.api.CampaignDto;
import ma.youcode.affiliatelink.offer.api.OfferApi;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * US6 - Publisher and Advertiser performance dashboards using batched aggregate queries (F-06, R-30..R-33, T-09).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DashboardService {

    private static final BigDecimal ZERO_MAD = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    private final ParticipationRepository participationRepository;
    private final ClickRepository clickRepository;
    private final ConversionRepository conversionRepository;
    private final CommissionRepository commissionRepository;
    private final OfferApi offerApi;

    public Page<PublisherDashboardRow> getPublisherDashboard(Long publisherId, Pageable pageable) {
        Page<Participation> page = participationRepository.findByPublisherId(publisherId, pageable);
        if (page.isEmpty()) {
            return Page.empty(pageable);
        }

        List<Long> ids = page.getContent().stream().map(Participation::getId).toList();
        List<Long> campaignIds = page.getContent().stream().map(Participation::getCampaignId).distinct().toList();
        Map<Long, CampaignDto> campaignsById = offerApi.getCampaignsByIds(campaignIds);
        Map<Long, ClickStatsProjection> clicksById = toClickMap(clickRepository.aggregateByParticipationIds(ids));
        Map<Long, Long> conversionsById = toCountMap(conversionRepository.countByParticipationIds(ids));
        Map<Long, EarningsPair> earningsById = toEarningsMap(commissionRepository.sumEarningsByParticipationIds(ids));

        List<PublisherDashboardRow> rows = page.getContent().stream()
                .map(p -> toPublisherRow(p, campaignsById.get(p.getCampaignId()),
                        clicksById.get(p.getId()),
                        conversionsById.getOrDefault(p.getId(), 0L),
                        earningsById.getOrDefault(p.getId(), EarningsPair.EMPTY)))
                .toList();
        return new PageImpl<>(rows, pageable, page.getTotalElements());
    }

    public Page<AdvertiserDashboardRow> getAdvertiserDashboard(Long advertiserId, Pageable pageable) {
        Page<CampaignDto> campaigns = offerApi.getCampaignsByAdvertiser(advertiserId, pageable);
        if (campaigns.isEmpty()) {
            return Page.empty(pageable);
        }
        List<AdvertiserDashboardRow> rows = buildAdvertiserRows(campaigns.getContent());
        return new PageImpl<>(rows, pageable, campaigns.getTotalElements());
    }

    public AdvertiserDashboardRow getAdvertiserCampaignDashboard(Long advertiserId, Long campaignId) {
        CampaignDto campaign = offerApi.getCampaignById(campaignId);
        if (!campaign.advertiserId().equals(advertiserId)) {
            throw new AccessDeniedException("You do not own this campaign");
        }
        return buildAdvertiserRows(List.of(campaign)).get(0);
    }

    private List<AdvertiserDashboardRow> buildAdvertiserRows(Collection<CampaignDto> campaigns) {
        List<Long> ids = campaigns.stream().map(CampaignDto::id).toList();
        Map<Long, ClickStatsProjection> clicksById = toClickMap(clickRepository.aggregateByCampaignIds(ids));
        Map<Long, Long> conversionsById = toCountMap(conversionRepository.countByCampaignIds(ids));
        Map<Long, EarningsPair> earningsById = toEarningsMap(commissionRepository.sumEarningsByCampaignIds(ids));

        return campaigns.stream()
                .map(c -> toAdvertiserRow(c, clicksById.get(c.id()),
                        conversionsById.getOrDefault(c.id(), 0L),
                        earningsById.getOrDefault(c.id(), EarningsPair.EMPTY)))
                .toList();
    }

    private static PublisherDashboardRow toPublisherRow(Participation p, CampaignDto campaign,
                                                        ClickStatsProjection clicks,
                                                        long conversions, EarningsPair earnings) {
        long total = clicks != null ? clicks.getTotalClicks() : 0L;
        long billable = clicks != null ? clicks.getBillableClicks() : 0L;
        String campaignName = campaign != null ? campaign.name() : null;
        return new PublisherDashboardRow(
                p.getId(), p.getCampaignId(), campaignName, p.getCode(), p.isActive(), p.getJoinedAt(),
                total, billable, total - billable, conversions,
                earnings.pending(), earnings.validated()
        );
    }

    private static AdvertiserDashboardRow toAdvertiserRow(CampaignDto c, ClickStatsProjection clicks,
                                                          long conversions, EarningsPair earnings) {
        long total = clicks != null ? clicks.getTotalClicks() : 0L;
        long billable = clicks != null ? clicks.getBillableClicks() : 0L;
        BigDecimal committed = earnings.pending().add(earnings.validated());
        BigDecimal budget = c.budget().setScale(2, RoundingMode.HALF_UP);
        BigDecimal remaining = budget.subtract(committed);
        return new AdvertiserDashboardRow(
                c.id(), c.name(), c.status(), c.payoutModel(), c.payoutValue(),
                total, billable, total - billable, conversions,
                earnings.pending(), earnings.validated(),
                budget, committed, remaining
        );
    }

    private static Map<Long, ClickStatsProjection> toClickMap(List<ClickStatsProjection> list) {
        return list.stream().collect(Collectors.toMap(ClickStatsProjection::getGroupId, Function.identity()));
    }

    private static Map<Long, Long> toCountMap(List<CountProjection> list) {
        return list.stream().collect(Collectors.toMap(CountProjection::getGroupId, CountProjection::getTotal));
    }

    private static Map<Long, EarningsPair> toEarningsMap(List<EarningsProjection> list) {
        Map<Long, EarningsPair> result = new HashMap<>();
        for (EarningsProjection row : list) {
            EarningsPair current = result.getOrDefault(row.getGroupId(), EarningsPair.EMPTY);
            BigDecimal amount = row.getTotalAmount().setScale(2, RoundingMode.HALF_UP);
            if (row.getStatus() == CommissionStatus.EN_ATTENTE) {
                result.put(row.getGroupId(), new EarningsPair(amount, current.validated()));
            } else if (row.getStatus() == CommissionStatus.VALIDEE) {
                result.put(row.getGroupId(), new EarningsPair(current.pending(), amount));
            }
        }
        return result;
    }

    private record EarningsPair(BigDecimal pending, BigDecimal validated) {
        static final EarningsPair EMPTY = new EarningsPair(ZERO_MAD, ZERO_MAD);
    }
}
