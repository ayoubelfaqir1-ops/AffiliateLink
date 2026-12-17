package ma.youcode.affiliatelink.affiliate;

import ma.youcode.affiliatelink.affiliate.dto.ParticipationResponse;
import ma.youcode.affiliatelink.affiliate.dto.PostbackRequest;
import ma.youcode.affiliatelink.affiliate.dto.PublisherDashboardRow;
import ma.youcode.affiliatelink.affiliate.entity.Click;
import ma.youcode.affiliatelink.affiliate.entity.ConversionType;
import ma.youcode.affiliatelink.affiliate.repository.ClickRepository;
import ma.youcode.affiliatelink.affiliate.repository.ParticipationRepository;
import ma.youcode.affiliatelink.affiliate.service.ConversionService;
import ma.youcode.affiliatelink.affiliate.service.DashboardService;
import ma.youcode.affiliatelink.affiliate.service.ParticipationService;
import ma.youcode.affiliatelink.affiliate.service.TrackingService;
import ma.youcode.affiliatelink.common.enums.Niche;
import ma.youcode.affiliatelink.common.exception.ResourceNotFoundException;
import ma.youcode.affiliatelink.offer.api.CampaignStatus;
import ma.youcode.affiliatelink.offer.api.OfferApi;
import ma.youcode.affiliatelink.offer.api.PayoutModel;
import ma.youcode.affiliatelink.offer.dto.CreateCampaignRequest;
import ma.youcode.affiliatelink.offer.dto.CreateOffreRequest;
import ma.youcode.affiliatelink.offer.dto.UpdateCampaignStatusRequest;
import ma.youcode.affiliatelink.offer.service.CampaignService;
import ma.youcode.affiliatelink.offer.service.OffreService;
import ma.youcode.affiliatelink.profile.dto.CreateAdvertiserRequest;
import ma.youcode.affiliatelink.profile.dto.CreatePublisherRequest;
import ma.youcode.affiliatelink.profile.dto.UpdateProfileStatusRequest;
import ma.youcode.affiliatelink.profile.entity.enums.ProfileStatus;
import ma.youcode.affiliatelink.profile.service.AdvertiserService;
import ma.youcode.affiliatelink.profile.service.ProfileAdminService;
import ma.youcode.affiliatelink.profile.service.PublisherService;
import ma.youcode.affiliatelink.support.AbstractPostgresContainerTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * US8 - End-to-end cross-module event synchronization on PostgreSQL (F-08, R-37..R-40).
 * Not @Transactional so @ApplicationModuleListener (AFTER_COMMIT) fires after each service call.
 */
@SpringBootTest
@DisplayName("Cross-Module Sync Integration Tests (US8)")
class CrossModuleSyncIntegrationTest extends AbstractPostgresContainerTest {

    @Autowired private AdvertiserService advertiserService;
    @Autowired private PublisherService publisherService;
    @Autowired private ProfileAdminService profileAdminService;
    @Autowired private OffreService offreService;
    @Autowired private CampaignService campaignService;
    @Autowired private OfferApi offerApi;
    @Autowired private ParticipationService participationService;
    @Autowired private ParticipationRepository participationRepository;
    @Autowired private ClickRepository clickRepository;
    @Autowired private TrackingService trackingService;
    @Autowired private ConversionService conversionService;
    @Autowired private DashboardService dashboardService;

    private static void awaitUntil(java.util.function.BooleanSupplier condition) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 5_000L;
        while (System.currentTimeMillis() < deadline) {
            if (condition.getAsBoolean()) {
                return;
            }
            Thread.sleep(50L);
        }
        assertThat(condition.getAsBoolean()).isTrue();
    }

    @Test
    @DisplayName("S-25 / R-37 / R-38: BudgetEpuise pauses campaign, deactivates participations, and link returns 404")
    void budgetExhaustedPausesCampaignAndDeactivatesLinks() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Long advId = advertiserService.createAdvertiser(
                new CreateAdvertiserRequest("salma-" + suffix + "@brand.ma", "Brand", "Beauty", "https://brand.ma")).id();
        Long pubId = publisherService.createPublisher(
                new CreatePublisherRequest("amine-" + suffix + "@pub.ma", "Amine", "Pub", Niche.TECH, "Bio", "MA")).id();
        profileAdminService.updateProfileStatus(advId, new UpdateProfileStatusRequest(ProfileStatus.ACTIVE));
        profileAdminService.updateProfileStatus(pubId, new UpdateProfileStatusRequest(ProfileStatus.ACTIVE));

        Long offreId = offreService.create(
                new CreateOffreRequest("Serum", "Desc", "https://brand.ma/serum", Niche.BEAUTY, Set.of("serum")), advId).id();
        LocalDate today = LocalDate.now();
        Long campaignId = offreService.createCampaign(offreId,
                new CreateCampaignRequest("Serum eclat", today.minusDays(1), today.plusDays(30),
                        new BigDecimal("1000.00"), PayoutModel.CPC, new BigDecimal("400.00")), advId).id();
        campaignService.updateStatus(campaignId, new UpdateCampaignStatusRequest(CampaignStatus.ACTIVE), advId);

        ParticipationResponse participation = participationService.join(campaignId, pubId);
        String code = participation.code();

        // Two billable clicks exhaust 1000 MAD (800 committed, 200 remaining < 400) -> BudgetEpuise
        trackingService.trackAndResolveRedirect(code, "203.0.113.10");
        trackingService.trackAndResolveRedirect(code, "203.0.113.11");

        awaitUntil(() -> offerApi.getCampaignById(campaignId).status() == CampaignStatus.PAUSED);
        awaitUntil(() -> !participationRepository.findByCode(code).orElseThrow().isActive());

        // Visitor C gets 404
        assertThatThrownBy(() -> trackingService.trackAndResolveRedirect(code, "203.0.113.12"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("S-33 / S-34 / R-39 / R-40: AdvertiserSuspended pauses campaigns, deactivates links, keeps dashboard history")
    void advertiserSuspendedPausesCampaignsDeactivatesLinksAndKeepsHistory() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Long advId = advertiserService.createAdvertiser(
                new CreateAdvertiserRequest("salma2-" + suffix + "@brand.ma", "Brand2", "Beauty", "https://brand2.ma")).id();
        Long pubId = publisherService.createPublisher(
                new CreatePublisherRequest("amine2-" + suffix + "@pub.ma", "Amine", "Pub2", Niche.TECH, "Bio", "MA")).id();
        profileAdminService.updateProfileStatus(advId, new UpdateProfileStatusRequest(ProfileStatus.ACTIVE));
        profileAdminService.updateProfileStatus(pubId, new UpdateProfileStatusRequest(ProfileStatus.ACTIVE));

        Long offreId = offreService.create(
                new CreateOffreRequest("Creme", "Desc", "https://brand2.ma/creme", Niche.BEAUTY, Set.of("creme")), advId).id();
        LocalDate today = LocalDate.now();
        Long campaignId = offreService.createCampaign(offreId,
                new CreateCampaignRequest("Creme solaire", today.minusDays(1), today.plusDays(30),
                        new BigDecimal("1000.00"), PayoutModel.CPA_FIXED, new BigDecimal("50.00")), advId).id();
        campaignService.updateStatus(campaignId, new UpdateCampaignStatusRequest(CampaignStatus.ACTIVE), advId);

        ParticipationResponse participation = participationService.join(campaignId, pubId);
        String code = participation.code();

        trackingService.trackAndResolveRedirect(code, "203.0.113.10");
        UUID clickUuid = clickRepository.findAll().stream()
                .filter(c -> c.getCampaignId().equals(campaignId))
                .findFirst().orElseThrow()
                .getClickId();
        conversionService.declare(advId, new PostbackRequest(clickUuid, "CMD-US8-" + suffix, ConversionType.SALE, null));

        // Kenza suspends Salma
        profileAdminService.updateProfileStatus(advId, new UpdateProfileStatusRequest(ProfileStatus.SUSPENDED));

        awaitUntil(() -> offerApi.getCampaignById(campaignId).status() == CampaignStatus.PAUSED);
        awaitUntil(() -> !participationRepository.findByCode(code).orElseThrow().isActive());

        // Link returns 404
        assertThatThrownBy(() -> trackingService.trackAndResolveRedirect(code, "203.0.113.11"))
                .isInstanceOf(ResourceNotFoundException.class);

        // S-34: past clicks, conversions, and commissions remain visible in Amine's dashboard
        Page<PublisherDashboardRow> dashboard = dashboardService.getPublisherDashboard(pubId, PageRequest.of(0, 20));
        assertThat(dashboard.getContent()).hasSize(1);
        PublisherDashboardRow row = dashboard.getContent().get(0);
        assertThat(row.active()).isFalse();
        assertThat(row.totalClicks()).isEqualTo(1);
        assertThat(row.conversions()).isEqualTo(1);
        assertThat(row.pendingEarnings()).isEqualByComparingTo("50.00");
    }
}
