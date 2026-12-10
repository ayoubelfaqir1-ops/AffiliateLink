package ma.youcode.affiliatelink.affiliate.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import ma.youcode.affiliatelink.affiliate.dto.ConversionResponse;
import ma.youcode.affiliatelink.affiliate.dto.PostbackRequest;
import ma.youcode.affiliatelink.affiliate.service.ConversionService;
import ma.youcode.affiliatelink.affiliate.service.PostbackResult;
import ma.youcode.affiliatelink.common.security.AuthenticatedUser;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * US3 - POST /api/v1/postbacks (ADVERTISER only, see SecurityConfig): 201 new conversion, 200 duplicate (R-12).
 */
@RestController
@RequestMapping("/api/v1/postbacks")
@RequiredArgsConstructor
public class PostbackController {

    private final ConversionService conversionService;

    @PostMapping
    public ResponseEntity<ConversionResponse> declare(
            @Valid @RequestBody PostbackRequest request,
            @AuthenticationPrincipal AuthenticatedUser currentUser
    ) {
        PostbackResult result = conversionService.declare(currentUser.id(), request);
        HttpStatus status = result.created() ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status).body(result.conversion());
    }
}
