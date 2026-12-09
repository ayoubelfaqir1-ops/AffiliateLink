package ma.youcode.affiliatelink.affiliate.controller;

import lombok.RequiredArgsConstructor;
import ma.youcode.affiliatelink.affiliate.dto.ParticipationResponse;
import ma.youcode.affiliatelink.affiliate.service.ParticipationService;
import ma.youcode.affiliatelink.common.security.AuthenticatedUser;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/campaigns")
@RequiredArgsConstructor
public class ParticipationController {

    private final ParticipationService participationService;

    @PostMapping("/{campaignId}/participations")
    public ResponseEntity<ParticipationResponse> join(
            @PathVariable Long campaignId,
            @AuthenticationPrincipal AuthenticatedUser currentUser
    ) {
        ParticipationResponse response = participationService.join(campaignId, currentUser.id());
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }
}
