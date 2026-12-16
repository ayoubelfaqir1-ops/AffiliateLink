package ma.youcode.affiliatelink.affiliate;

import ma.youcode.affiliatelink.affiliate.dto.AdvertiserDashboardRow;
import ma.youcode.affiliatelink.affiliate.dto.CommissionDecision;
import ma.youcode.affiliatelink.affiliate.dto.CommissionDecisionRequest;
import ma.youcode.affiliatelink.affiliate.dto.CommissionResponse;
import ma.youcode.affiliatelink.affiliate.dto.PostbackRequest;
import ma.youcode.affiliatelink.affiliate.dto.PublisherDashboardRow;
import ma.youcode.affiliatelink.affiliate.entity.Commission;
import ma.youcode.affiliatelink.affiliate.entity.CommissionStatus;
import ma.youcode.affiliatelink.affiliate.entity.ConversionType;
import ma.youcode.affiliatelink.affiliate.entity.Participation;
import ma.youcode.affiliatelink.affiliate.repository.ClickRepository;
import ma.youcode.affiliatelink.affiliate.repository.CommissionRepository;
import ma.youcode.affiliatelink.affiliate.repository.ParticipationRepository;
import ma.youcode.affiliatelink.affiliate.service.CommissionService;
import ma.youcode.affiliatelink.affiliate.service.ConversionService;
import ma.youcode.affiliatelink.affiliate.service.DashboardService;
import ma.youcode.affiliatelink.affiliate.service.PostbackResult;
import ma.youcode.affiliatelink.affiliate.service.TrackingService;
import ma.youcode.affiliatelink.common.enums.Role;
import ma.youcode.affiliatelink.common.security.AuthenticatedUser;
import ma.youcode.affiliatelink.offer.api.CampaignDto;
import ma.youcode.affiliatelink.offer.api.CampaignStatus;
import ma.youcode.affiliatelink.offer.api.OfferApi;
import ma.youcode.affiliatelink.offer.api.PayoutModel;
import ma.youcode.affiliatelink.support.AbstractPostgresContainerTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@SpringBootTest
@DisplayName("Affiliate Module: Dashboard & Commission Listing Integration Tests (US6)")
class DashboardIntegrationTest extends AbstractPostgresContainerTest {

    @Autowired private ParticipationRepository participationRepository;
    @Autowired private ClickRepository clickRepository;
    @Autowired private CommissionRepository commissionRepository;
    @Autowired private TrackingService trackingService;
    @Autowired private ConversionService conversionService;
    @Autowired private CommissionService commissionService;
    @Autowired private DashboardService dashboardService;

    @MockitoBean
    private OfferApi offerApi;

    @Test
    @DisplayName("S-06 / S-07 / R-30 / R-31: dashboards exclude REFUSEE from earnings and match committed budget")
    void dashboardsAggregateEndToEndOnPostgres() {
        long campaignId = ThreadLocalRandom.current().nextLong(100_000, 999_999);
        long advertiserId = ThreadLocalRandom.current().nextLong(100_000, 999_999);
        long publisherId = ThreadLocalRandom.current().nextLong(100_000, 999_999);

        LocalDate today = LocalDate.now();
        CampaignDto campaign = new CampaignDto(
                campaignId, 1L, advertiserId, "https://brand.example.com/product", "Crème solaire",
                today.minusDays(1), today.plusDays(30),
                new BigDecimal("1000.00"), PayoutModel.CPA_FIXED, new BigDecimal("50.00"), CampaignStatus.ACTIVE
        );
        when(offerApi.getCampaignById(campaignId)).thenReturn(campaign);
        when(offerApi.getCampaignsByAdvertiser(eq(advertiserId), any()))
                .thenReturn(new PageImpl<>(List.of(campaign)));

        String code = "d" + UUID.randomUUID().toString().substring(0, 9);
        Participation participation = participationRepository.save(
                new Participation(publisherId, campaignId, advertiserId, code, Instant.now()));

        // 3 clicks: Visitor A twice within 10 min (1 billable, 1 non-billable) + Visitor B (1 billable)
        trackingService.trackAndResolveRedirect(code, "203.0.113.10");
        trackingService.trackAndResolveRedirect(code, "203.0.113.10");
        trackingService.trackAndResolveRedirect(code, "203.0.113.11");

        UUID clickUuid = clickRepository.findAll().stream()
                .filter(c -> c.getParticipationId().equals(participation.getId()))
                .findFirst()
                .orElseThrow()
                .getClickId();

        // 2 conversions: first VALIDEE (50 MAD), second REFUSEE (50 MAD)
        PostbackResult first = conversionService.declare(
                advertiserId, new PostbackRequest(clickUuid, "CMD-D1-" + UUID.randomUUID(), ConversionType.SALE, null));
        PostbackResult second = conversionService.declare(
                advertiserId, new PostbackRequest(clickUuid, "CMD-D2-" + UUID.randomUUID(), ConversionType.SALE, null));

        List<Commission> commissions = commissionRepository.findAll().stream()
                .filter(c -> c.getCampaignId().equals(campaignId))
                .toList();
        Long firstCommId = commissions.stream()
                .filter(c -> first.conversion().id().equals(c.getConversionId())).findFirst().orElseThrow().getId();
        Long secondCommId = commissions.stream()
                .filter(c -> second.conversion().id().equals(c.getConversionId())).findFirst().orElseThrow().getId();

        commissionService.decide(advertiserId, firstCommId, new CommissionDecisionRequest(CommissionDecision.VALIDER, null));
        commissionService.decide(advertiserId, secondCommId, new CommissionDecisionRequest(CommissionDecision.REFUSER, "commande annulée"));

        // Publisher dashboard (S-06): 3 clicks (2 billable, 1 non-billable), 2 conversions, 50 validated, 0 pending
        Page<PublisherDashboardRow> pubPage = dashboardService.getPublisherDashboard(publisherId, PageRequest.of(0, 20));
        assertThat(pubPage.getContent()).hasSize(1);
        PublisherDashboardRow pubRow = pubPage.getContent().get(0);
        assertThat(pubRow.totalClicks()).isEqualTo(3);
        assertThat(pubRow.billableClicks()).isEqualTo(2);
        assertThat(pubRow.nonBillableClicks()).isEqualTo(1);
        assertThat(pubRow.conversions()).isEqualTo(2);
        assertThat(pubRow.validatedEarnings()).isEqualByComparingTo("50.00");
        assertThat(pubRow.pendingEarnings()).isEqualByComparingTo("0.00");

        // Advertiser dashboard (S-07): 50 committed of 1000, 950 remaining
        Page<AdvertiserDashboardRow> advPage = dashboardService.getAdvertiserDashboard(advertiserId, PageRequest.of(0, 20));
        assertThat(advPage.getContent()).hasSize(1);
        AdvertiserDashboardRow advRow = advPage.getContent().get(0);
        assertThat(advRow.committed()).isEqualByComparingTo("50.00");
        assertThat(advRow.remaining()).isEqualByComparingTo("950.00");

        // Refused commission is listed with its motif
        AuthenticatedUser pubUser = new AuthenticatedUser(publisherId, "amine@pub.ma", "", Role.PUBLISHER, true);
        Page<CommissionResponse> refused = commissionService.listCommissions(
                pubUser, CommissionStatus.REFUSEE, PageRequest.of(0, 20));
        assertThat(refused.getContent()).hasSize(1);
        assertThat(refused.getContent().get(0).motif()).isEqualTo("commande annulée");
    }
}
