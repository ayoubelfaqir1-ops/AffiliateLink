package ma.youcode.affiliatelink.affiliate.controller;

import ma.youcode.affiliatelink.affiliate.service.TrackingService;
import ma.youcode.affiliatelink.common.exception.ResourceNotFoundException;
import ma.youcode.affiliatelink.security.SecurityConfig;
import ma.youcode.affiliatelink.security.service.JwtService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.net.URI;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(RedirectController.class)
@Import(SecurityConfig.class)
@DisplayName("Affiliate Module: RedirectController Web Slice Tests (@WebMvcTest)")
class RedirectControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private TrackingService trackingService;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @Test
    @DisplayName("GET /r/{code} - Public route returns 302 Found with Location header")
    void shouldReturn302WithLocation() throws Exception {
        URI target = URI.create("https://brand.example.com/offer?aff_click_id=11111111-1111-1111-1111-111111111111");
        when(trackingService.trackAndResolveRedirect("abc1234567", "203.0.113.5")).thenReturn(target);

        mockMvc.perform(get("/r/abc1234567").with(req -> {
                    req.setRemoteAddr("203.0.113.5");
                    return req;
                }))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", target.toString()));

        verify(trackingService).trackAndResolveRedirect("abc1234567", "203.0.113.5");
    }

    @Test
    @DisplayName("R-10: a client-supplied X-Forwarded-For header is ignored (cannot be used to fake a new visitor)")
    void forwardedHeaderFromClientIsIgnored() throws Exception {
        URI target = URI.create("https://brand.example.com/offer?aff_click_id=11111111-1111-1111-1111-111111111111");
        when(trackingService.trackAndResolveRedirect("abc1234567", "203.0.113.5")).thenReturn(target);

        mockMvc.perform(get("/r/abc1234567")
                        .header("X-Forwarded-For", "6.6.6.6")
                        .with(req -> {
                            req.setRemoteAddr("203.0.113.5");
                            return req;
                        }))
                .andExpect(status().isFound());

        verify(trackingService).trackAndResolveRedirect("abc1234567", "203.0.113.5");
        verify(trackingService, never()).trackAndResolveRedirect(eq("abc1234567"), eq("6.6.6.6"));
    }

    @Test
    @DisplayName("GET /r/{code} - Returns 404 Not Found when link is unknown or inactive")
    void shouldReturn404WhenNotFound() throws Exception {
        when(trackingService.trackAndResolveRedirect("missing", "127.0.0.1"))
                .thenThrow(new ResourceNotFoundException("Affiliate link not found"));

        mockMvc.perform(get("/r/missing").with(req -> {
            req.setRemoteAddr("127.0.0.1");
            return req;
        }))
                .andExpect(status().isNotFound());
    }
}
