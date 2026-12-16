package ma.youcode.affiliatelink.affiliate.controller;

import ma.youcode.affiliatelink.affiliate.config.AffiliateConfig;
import ma.youcode.affiliatelink.affiliate.config.AffiliateWebConfig;
import ma.youcode.affiliatelink.affiliate.config.PostbackRateLimitInterceptor;
import ma.youcode.affiliatelink.affiliate.dto.ConversionResponse;
import ma.youcode.affiliatelink.affiliate.entity.ConversionType;
import ma.youcode.affiliatelink.affiliate.service.ConversionService;
import ma.youcode.affiliatelink.affiliate.service.PostbackRateLimiter;
import ma.youcode.affiliatelink.affiliate.service.PostbackResult;
import ma.youcode.affiliatelink.common.enums.Role;
import ma.youcode.affiliatelink.common.security.AuthenticatedUser;
import ma.youcode.affiliatelink.security.JwtAuthenticationFilter;
import ma.youcode.affiliatelink.security.SecurityConfig;
import ma.youcode.affiliatelink.security.service.JwtService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.UUID;

import static org.hamcrest.Matchers.matchesPattern;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(PostbackController.class)
@Import({
        SecurityConfig.class, JwtAuthenticationFilter.class, JwtService.class,
        AffiliateConfig.class, AffiliateWebConfig.class, PostbackRateLimitInterceptor.class, PostbackRateLimiter.class
})
@TestPropertySource(properties = "affiliate.postback.rate-limit.per-minute=5")
@DisplayName("Affiliate Module: Postback Rate Limit Web Slice Tests (US7)")
class PostbackRateLimitWebTest {

    private static final UUID CLICK_UUID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final String BODY = """
            {"clickId": "11111111-1111-1111-1111-111111111111", "orderId": "CMD-1001", "type": "SALE"}
            """;

    @Autowired private MockMvc mockMvc;

    @MockitoBean private ConversionService conversionService;
    @MockitoBean private UserDetailsService userDetailsService;

    private static AuthenticatedUser advertiser(long id, String email) {
        return new AuthenticatedUser(id, email, "", Role.ADVERTISER, true);
    }

    @Test
    @DisplayName("S-31 / S-32 / R-35 / R-36: 6th postback returns 429 ProblemDetail + Retry-After without calling service; other advertiser unaffected")
    void sixthPostbackReturns429WhileOtherAdvertiserSucceeds() throws Exception {
        ConversionResponse dto = new ConversionResponse(
                1L, CLICK_UUID, "CMD-1001", ConversionType.SALE, null, Instant.parse("2026-12-10T12:00:00Z"));
        when(conversionService.declare(eq(20L), any())).thenReturn(new PostbackResult(dto, false));
        when(conversionService.declare(eq(30L), any())).thenReturn(new PostbackResult(dto, true));

        AuthenticatedUser salma = advertiser(20L, "salma@brand.ma");
        AuthenticatedUser karim = advertiser(30L, "karim@brand.ma");

        // 5 postbacks (even duplicates) succeed
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(post("/api/v1/postbacks")
                            .with(user(salma))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(BODY))
                    .andExpect(status().isOk());
        }

        // 6th postback -> 429 ProblemDetail + Retry-After, service NOT called
        mockMvc.perform(post("/api/v1/postbacks")
                        .with(user(salma))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isTooManyRequests())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(header().string("Retry-After", matchesPattern("\\d+")));

        verify(conversionService, times(5)).declare(eq(20L), any());

        // Karim is unaffected
        mockMvc.perform(post("/api/v1/postbacks")
                        .with(user(karim))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isCreated());
    }
}
