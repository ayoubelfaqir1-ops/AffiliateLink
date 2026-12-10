package ma.youcode.affiliatelink.affiliate.controller;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import ma.youcode.affiliatelink.affiliate.service.TrackingService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;

@RestController
@RequiredArgsConstructor
public class RedirectController {

    private final TrackingService trackingService;

    /**
     * Public (R-06). getRemoteAddr() is the right source: with server.forward-headers-strategy=native, Tomcat
     * applies X-Forwarded-For only when it comes from a trusted proxy. Reading the header by hand would let any
     * visitor send a new fake IP on every request and make every click billable (R-10).
     */
    @GetMapping("/r/{code}")
    public ResponseEntity<Void> redirect(@PathVariable String code, HttpServletRequest request) {
        URI targetUri = trackingService.trackAndResolveRedirect(code, request.getRemoteAddr());
        return ResponseEntity.status(HttpStatus.FOUND).location(targetUri).build();
    }
}
