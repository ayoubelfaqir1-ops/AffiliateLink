package ma.youcode.affiliatelink.affiliate.service;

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
import ma.youcode.affiliatelink.offer.api.CampaignStatus;
import ma.youcode.affiliatelink.offer.api.OfferApi;
import ma.youcode.affiliatelink.offer.api.PayoutModel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("Affiliate Module: DashboardService Unit Tests (US6)")
class DashboardServiceTest {

    private static final Long PUBLISHER_ID = 10L;
    private static final Long ADVERTISER_ID = 20L;
    private static final Long CAMPAIGN_ID = 7L;
    private static final Long PARTICIPATION_ID = 100L;

    @Mock private ParticipationRepository participationRepository;
    @Mock private ClickRepository clickRepository;
    @Mock private ConversionRepository conversionRepository;
    @Mock private CommissionRepository commissionRepository;
    @Mock private OfferApi offerApi;

    @InjectMocks
    private DashboardService dashboardService;

    private static ClickStatsProjection clickStats(Long groupId, long total, long billable) {
        return new ClickStatsProjection() {
            @Override public Long getGroupId() { return groupId; }
            @Override public long getTotalClicks() { return total; }
            @Override public long getBillableClicks() { return billable; }
        };
    }

    private static CountProjection countProj(Long groupId, long total) {
        return new CountProjection() {
            @Override public Long getGroupId() { return groupId; }
            @Override public long getTotal() { return total; }
        };
    }

    private static EarningsProjection earningsProj(Long groupId, CommissionStatus status, String amount) {
        return new EarningsProjection() {
            @Override public Long getGroupId() { return groupId; }
            @Override public CommissionStatus getStatus() { return status; }
            @Override public BigDecimal getTotalAmount() { return new BigDecimal(amount); }
        };
    }

    private static CampaignDto campaign(Long advertiserId) {
        return new CampaignDto(
                CAMPAIGN_ID, 1L, advertiserId, "https://brand.example.com/p", "Crème solaire",
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31),
                new BigDecimal("1000.00"), PayoutModel.CPA_FIXED, new BigDecimal("50.00"), CampaignStatus.ACTIVE
        );
    }

    @Test
    @DisplayName("R-30 / S-06: publisher dashboard aggregates clicks, conversions, and pending/validated earnings")
    void publisherDashboardAggregates() {
        Participation p = new Participation(PUBLISHER_ID, CAMPAIGN_ID, ADVERTISER_ID, "code123456", Instant.now());
        ReflectionTestUtils.setField(p, "id", PARTICIPATION_ID);
        PageRequest pageable = PageRequest.of(0, 20);

        when(participationRepository.findByPublisherId(PUBLISHER_ID, pageable))
                .thenReturn(new PageImpl<>(List.of(p), pageable, 1));
        when(offerApi.getCampaignsByIds(List.of(CAMPAIGN_ID)))
                .thenReturn(Map.of(CAMPAIGN_ID, campaign(ADVERTISER_ID)));
        when(clickRepository.aggregateByParticipationIds(List.of(PARTICIPATION_ID)))
                .thenReturn(List.of(clickStats(PARTICIPATION_ID, 3, 2)));
        when(conversionRepository.countByParticipationIds(List.of(PARTICIPATION_ID)))
                .thenReturn(List.of(countProj(PARTICIPATION_ID, 2)));
        when(commissionRepository.sumEarningsByParticipationIds(List.of(PARTICIPATION_ID)))
                .thenReturn(List.of(
                        earningsProj(PARTICIPATION_ID, CommissionStatus.VALIDEE, "50.00"),
                        earningsProj(PARTICIPATION_ID, CommissionStatus.EN_ATTENTE, "25.00")
                ));

        Page<PublisherDashboardRow> result = dashboardService.getPublisherDashboard(PUBLISHER_ID, pageable);

        assertThat(result.getContent()).hasSize(1);
        PublisherDashboardRow row = result.getContent().get(0);
        assertThat(row.campaignName()).isEqualTo("Crème solaire");
        assertThat(row.totalClicks()).isEqualTo(3);
        assertThat(row.billableClicks()).isEqualTo(2);
        assertThat(row.nonBillableClicks()).isEqualTo(1);
        assertThat(row.conversions()).isEqualTo(2);
        assertThat(row.validatedEarnings()).isEqualByComparingTo("50.00");
        assertThat(row.pendingEarnings()).isEqualByComparingTo("25.00");
    }

    @Test
    @DisplayName("T-09: empty participation page skips aggregate queries")
    void emptyPublisherDashboardSkipsAggregates() {
        PageRequest pageable = PageRequest.of(0, 20);
        when(participationRepository.findByPublisherId(PUBLISHER_ID, pageable)).thenReturn(Page.empty(pageable));

        Page<PublisherDashboardRow> result = dashboardService.getPublisherDashboard(PUBLISHER_ID, pageable);

        assertThat(result).isEmpty();
        verifyNoInteractions(clickRepository, conversionRepository, commissionRepository);
    }

    @Test
    @DisplayName("R-31 / S-07: advertiser dashboard computes budget, committed, and remaining")
    void advertiserDashboardAggregatesWithBudget() {
        PageRequest pageable = PageRequest.of(0, 20);
        when(offerApi.getCampaignsByAdvertiser(ADVERTISER_ID, pageable))
                .thenReturn(new PageImpl<>(List.of(campaign(ADVERTISER_ID)), pageable, 1));
        when(clickRepository.aggregateByCampaignIds(List.of(CAMPAIGN_ID)))
                .thenReturn(List.of(clickStats(CAMPAIGN_ID, 3, 2)));
        when(conversionRepository.countByCampaignIds(List.of(CAMPAIGN_ID)))
                .thenReturn(List.of(countProj(CAMPAIGN_ID, 2)));
        when(commissionRepository.sumEarningsByCampaignIds(List.of(CAMPAIGN_ID)))
                .thenReturn(List.of(earningsProj(CAMPAIGN_ID, CommissionStatus.VALIDEE, "50.00")));

        Page<AdvertiserDashboardRow> result = dashboardService.getAdvertiserDashboard(ADVERTISER_ID, pageable);

        AdvertiserDashboardRow row = result.getContent().get(0);
        assertThat(row.budget()).isEqualByComparingTo("1000.00");
        assertThat(row.committed()).isEqualByComparingTo("50.00");
        assertThat(row.remaining()).isEqualByComparingTo("950.00");
    }

    @Test
    @DisplayName("R-32: advertiser campaign dashboard rejects non-owner with 403 AccessDeniedException")
    void advertiserCampaignDashboardRejectsNonOwner() {
        when(offerApi.getCampaignById(CAMPAIGN_ID)).thenReturn(campaign(999L));

        assertThatThrownBy(() -> dashboardService.getAdvertiserCampaignDashboard(ADVERTISER_ID, CAMPAIGN_ID))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(clickRepository, conversionRepository, commissionRepository);
    }
}
