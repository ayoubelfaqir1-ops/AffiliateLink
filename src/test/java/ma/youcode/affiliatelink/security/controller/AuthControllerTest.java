package ma.youcode.affiliatelink.security.controller;

import ma.youcode.affiliatelink.common.enums.Role;
import ma.youcode.affiliatelink.common.exception.BusinessRuleException;
import ma.youcode.affiliatelink.security.SecurityConfig;
import ma.youcode.affiliatelink.security.dto.RegisterResponse;
import ma.youcode.affiliatelink.security.service.AuthService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AuthController.class)
@Import(SecurityConfig.class)
@DisplayName("Security Module: AuthController Web Slice Tests (@WebMvcTest)")
class AuthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuthService authService;

    @Test
    @DisplayName("POST /api/auth/register/advertiser - Should return 201 without password in response")
    void shouldRegisterAdvertiserAndReturn201() throws Exception {
        RegisterResponse response = new RegisterResponse(
                1L, "adv@example.com", Role.ADVERTISER, "PENDING", LocalDateTime.now()
        );
        when(authService.registerAdvertiser(any())).thenReturn(response);

        String body = """
                {
                  "email": "adv@example.com",
                  "password": "Password123!",
                  "companyName": "Acme Corp",
                  "sector": "Tech",
                  "website": "https://acme.example.com"
                }
                """;

        mockMvc.perform(post("/api/auth/register/advertiser")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.email").value("adv@example.com"))
                .andExpect(jsonPath("$.role").value("ADVERTISER"))
                .andExpect(jsonPath("$.password").doesNotExist());
    }

    @Test
    @DisplayName("POST /api/auth/register/publisher - Should return 201 without password in response")
    void shouldRegisterPublisherAndReturn201() throws Exception {
        RegisterResponse response = new RegisterResponse(
                2L, "pub@example.com", Role.PUBLISHER, "PENDING", LocalDateTime.now()
        );
        when(authService.registerPublisher(any())).thenReturn(response);

        String body = """
                {
                  "email": "pub@example.com",
                  "password": "Password123!",
                  "firstName": "Sara",
                  "lastName": "Benali",
                  "niche": "TECH",
                  "bio": "Tech creator",
                  "country": "Morocco"
                }
                """;

        mockMvc.perform(post("/api/auth/register/publisher")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(2))
                .andExpect(jsonPath("$.role").value("PUBLISHER"))
                .andExpect(jsonPath("$.password").doesNotExist());
    }

    @Test
    @DisplayName("POST /api/auth/register/advertiser - Should return 409 when email already exists")
    void shouldReturn409WhenEmailAlreadyUsed() throws Exception {
        when(authService.registerAdvertiser(any()))
                .thenThrow(new BusinessRuleException("Email is already in use"));

        String body = """
                {
                  "email": "dup@example.com",
                  "password": "Password123!",
                  "companyName": "Acme Corp",
                  "sector": "Tech",
                  "website": "https://acme.example.com"
                }
                """;

        mockMvc.perform(post("/api/auth/register/advertiser")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("POST /api/auth/register/advertiser - Should return 400 when payload is invalid")
    void shouldReturn400WhenInvalidPayload() throws Exception {
        String body = """
                {
                  "email": "not-an-email",
                  "password": "123",
                  "companyName": "",
                  "sector": "",
                  "website": ""
                }
                """;

        mockMvc.perform(post("/api/auth/register/advertiser")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());
    }
}
