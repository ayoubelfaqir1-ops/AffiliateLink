package ma.youcode.affiliatelink.affiliate.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import ma.youcode.affiliatelink.affiliate.service.PostbackRateLimiter;
import ma.youcode.affiliatelink.common.security.AuthenticatedUser;
import org.springframework.http.HttpMethod;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * US7 - Enforces per-advertiser rate limiting on POST /api/v1/postbacks before controller execution (ADR-0004).
 */
@Component
@RequiredArgsConstructor
public class PostbackRateLimitInterceptor implements HandlerInterceptor {

    private final PostbackRateLimiter rateLimiter;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!HttpMethod.POST.matches(request.getMethod())) {
            return true;
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AuthenticatedUser user) {
            rateLimiter.consumeOrThrow(user.id());
        }
        return true;
    }
}
