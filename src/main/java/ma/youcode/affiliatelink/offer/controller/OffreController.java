package ma.youcode.affiliatelink.offer.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import ma.youcode.affiliatelink.common.enums.Niche;
import ma.youcode.affiliatelink.common.security.AuthenticatedUser;
import ma.youcode.affiliatelink.offer.dto.CampaignResponse;
import ma.youcode.affiliatelink.offer.dto.CreateCampaignRequest;
import ma.youcode.affiliatelink.offer.dto.CreateOffreRequest;
import ma.youcode.affiliatelink.offer.dto.OffreResponse;
import ma.youcode.affiliatelink.offer.dto.UpdateOffreRequest;
import ma.youcode.affiliatelink.offer.service.OffreService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/offres")
@RequiredArgsConstructor
public class OffreController {

    private final OffreService offreService;

    @PostMapping
    public ResponseEntity<OffreResponse> create(
            @Valid @RequestBody CreateOffreRequest request,
            @AuthenticationPrincipal AuthenticatedUser currentUser
    ) {
        OffreResponse offreResponse = offreService.create(request, currentUser.id());
        return ResponseEntity.status(HttpStatus.CREATED).body(offreResponse);
    }

    @GetMapping
    public ResponseEntity<Page<OffreResponse>> searchOffres(
            @RequestParam(required = false) Niche niche,
            @RequestParam(required = false) Long advertiserId,
            @RequestParam(required = false) String tag,
            @RequestParam(required = false) String keyword,
            @PageableDefault(size = 10, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        Page<OffreResponse> page = offreService.searchOffres(niche, advertiserId, tag, keyword, pageable);
        return ResponseEntity.ok(page);
    }

    @GetMapping("/{id}")
    public ResponseEntity<OffreResponse> getOffreById(@PathVariable Long id) {
        return ResponseEntity.ok(offreService.getOffreById(id));
    }

    @PutMapping("/{id}")
    public ResponseEntity<OffreResponse> update(
            @PathVariable Long id,
            @Valid @RequestBody UpdateOffreRequest request,
            @AuthenticationPrincipal AuthenticatedUser currentUser
    ) {
        OffreResponse offreResponse = offreService.updateOffre(id, request, currentUser.id());
        return ResponseEntity.ok(offreResponse);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(
            @PathVariable Long id,
            @AuthenticationPrincipal AuthenticatedUser currentUser
    ) {
        offreService.deleteOffre(id, currentUser.id());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/campaigns")
    public ResponseEntity<CampaignResponse> createCampaign(
            @PathVariable Long id,
            @Valid @RequestBody CreateCampaignRequest request,
            @AuthenticationPrincipal AuthenticatedUser currentUser
    ) {
        CampaignResponse campaignResponse = offreService.createCampaign(id, request, currentUser.id());
        return ResponseEntity.status(HttpStatus.CREATED).body(campaignResponse);
    }
}
