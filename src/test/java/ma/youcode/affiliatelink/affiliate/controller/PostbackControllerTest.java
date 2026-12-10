package ma.youcode.affiliatelink.affiliate.controller;

import ma.youcode.affiliatelink.affiliate.dto.ConversionResponse;
import ma.youcode.affiliatelink.affiliate.dto.PostbackRequest;
import ma.youcode.affiliatelink.affiliate.entity.ConversionType;
import ma.youcode.affiliatelink.affiliate.service.ConversionService;
import ma.youcode.affiliatelink.affiliate.service.PostbackResult;
import ma.youcode.affiliatelink.common.enums.Role;
import ma.youcode.affiliatelink.common.exception.InvalidRequestException;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PostbackController.class)
@Import({SecurityConfig.class, JwtAuthenticationFilter.class, JwtService.class})
@DisplayName("Affiliate Module: PostbackController Web Slice Tests (US3)")
class PostbackControllerTest {

    private static final String URL = "/api/v1/postbacks";
    private static final UUID CLICK_UUID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final String VALID_BODY =
            "{\"clickId\":\"11111111-1111-1111-1111-111111111111\",\"orderId\":\"CMD-1001\",\"type\":\"SALE\"}";

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtService jwtService;

    @MockitoBean private ConversionService conversionService;
    @MockitoBean private UserDetailsService userDetailsService;

    private String bearer(Long id, String email, Role role) {
        when(userDetailsService.loadUserByUsername(email))
                .thenReturn(new AuthenticatedUser(id, email, "encoded", role, true));
        return "Bearer " + jwtService.generateAccessToken(id, email, role);
    }

    private static ConversionResponse response() {
        return new ConversionResponse(500L, CLICK_UUID, "CMD-1001", ConversionType.SALE, null,
                Instant.parse("2026-12-10T12:00:00Z"));
    }

    @Test
    @DisplayName("S-03: new conversion - 201 with the conversion, advertiser id taken from the token")
    void newConversionIs201() throws Exception {
        when(conversionService.declare(eq(20L), any(PostbackRequest.class)))
                .thenReturn(new PostbackResult(response(), true));

        mockMvc.perform(post(URL).header("Authorization", bearer(20L, "salma@demo.ma", Role.ADVERTISER))
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(500))
                .andExpect(jsonPath("$.clickId").value(CLICK_UUID.toString()))
                .andExpect(jsonPath("$.orderId").value("CMD-1001"))
                .andExpect(jsonPath("$.type").value("SALE"));

        verify(conversionService).declare(eq(20L), any(PostbackRequest.class));
    }

    @Test
    @DisplayName("R-12 / S-04: duplicate - 200 with the same conversion")
    void duplicateIs200() throws Exception {
        when(conversionService.declare(eq(20L), any(PostbackRequest.class)))
                .thenReturn(new PostbackResult(response(), false));

        mockMvc.perform(post(URL).header("Authorization", bearer(20L, "salma@demo.ma", Role.ADVERTISER))
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(500));
    }

    @Test
    @DisplayName("R-11 / S-21: publisher posts - 403, service never called")
    void publisherForbidden() throws Exception {
        mockMvc.perform(post(URL).header("Authorization", bearer(5L, "amine@demo.ma", Role.PUBLISHER))
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isForbidden());

        verifyNoInteractions(conversionService);
    }

    @Test
    @DisplayName("No token - 401")
    void noTokenUnauthorized() throws Exception {
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(conversionService);
    }

    @Test
    @DisplayName("Missing orderId and type - 400 with field errors, service never called")
    void invalidBodyIs400() throws Exception {
        mockMvc.perform(post(URL).header("Authorization", bearer(20L, "salma@demo.ma", Role.ADVERTISER))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"clickId\":\"11111111-1111-1111-1111-111111111111\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.orderId").exists())
                .andExpect(jsonPath("$.errors.type").exists());

        verifyNoInteractions(conversionService);
    }

    @Test
    @DisplayName("Negative amount - 400")
    void negativeAmountIs400() throws Exception {
        mockMvc.perform(post(URL).header("Authorization", bearer(20L, "salma@demo.ma", Role.ADVERTISER))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"clickId\":\"11111111-1111-1111-1111-111111111111\",\"orderId\":\"CMD-1\",\"type\":\"SALE\",\"amount\":-5}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(conversionService);
    }

    @Test
    @DisplayName("R-18: CPA_PERCENT without amount (thrown by the service) - 400")
    void cpaPercentWithoutAmountIs400() throws Exception {
        when(conversionService.declare(eq(20L), any(PostbackRequest.class)))
                .thenThrow(new InvalidRequestException("amount is required"));

        mockMvc.perform(post(URL).header("Authorization", bearer(20L, "salma@demo.ma", Role.ADVERTISER))
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isBadRequest());
    }
}
