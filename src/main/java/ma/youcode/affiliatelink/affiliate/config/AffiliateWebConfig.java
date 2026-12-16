package ma.youcode.affiliatelink.affiliate.config;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Registers the postback rate-limit interceptor on /api/v1/postbacks only (ADR-0004).
 */
@Configuration
public class AffiliateWebConfig implements WebMvcConfigurer {

    private final ObjectProvider<PostbackRateLimitInterceptor> rateLimitInterceptorProvider;

    public AffiliateWebConfig(ObjectProvider<PostbackRateLimitInterceptor> rateLimitInterceptorProvider) {
        this.rateLimitInterceptorProvider = rateLimitInterceptorProvider;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        PostbackRateLimitInterceptor interceptor = rateLimitInterceptorProvider.getIfAvailable();
        if (interceptor != null) {
            registry.addInterceptor(interceptor).addPathPatterns("/api/v1/postbacks");
        }
    }
}
