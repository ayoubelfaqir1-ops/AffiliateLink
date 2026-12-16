package ma.youcode.affiliatelink.affiliate.controller;

import lombok.RequiredArgsConstructor;
import ma.youcode.affiliatelink.affiliate.dto.AdvertiserDashboardRow;
import ma.youcode.affiliatelink.affiliate.dto.PublisherDashboardRow;
import ma.youcode.affiliatelink.affiliate.service.DashboardService;
import ma.youcode.affiliatelink.common.security.AuthenticatedUser;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * US6 - Publisher and Advertiser dashboards (F-06, R-30..R-33).
 */
@RestController
@RequestMapping("/api/v1/dashboard")
@RequiredArgsConstructor
public class DashboardController {

    private static final int DEFAULT_SIZE = 20;
    private static final int MAX_SIZE = 100;

    private final DashboardService dashboardService;

    @GetMapping("/publisher")
    public ResponseEntity<Page<PublisherDashboardRow>> publisherDashboard(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "" + DEFAULT_SIZE) int size
    ) {
        return ResponseEntity.ok(dashboardService.getPublisherDashboard(currentUser.id(), capped(page, size)));
    }

    @GetMapping("/advertiser")
    public ResponseEntity<Page<AdvertiserDashboardRow>> advertiserDashboard(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "" + DEFAULT_SIZE) int size
    ) {
        return ResponseEntity.ok(dashboardService.getAdvertiserDashboard(currentUser.id(), capped(page, size)));
    }

    @GetMapping("/advertiser/campaigns/{campaignId}")
    public ResponseEntity<AdvertiserDashboardRow> advertiserCampaignDashboard(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable Long campaignId
    ) {
        return ResponseEntity.ok(dashboardService.getAdvertiserCampaignDashboard(currentUser.id(), campaignId));
    }

    static Pageable capped(int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), MAX_SIZE);
        return PageRequest.of(safePage, safeSize);
    }
}
