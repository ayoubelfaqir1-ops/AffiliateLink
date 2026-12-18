package ma.youcode.affiliatelink.security.controller;

import ma.youcode.affiliatelink.common.enums.Role;
import ma.youcode.affiliatelink.common.exception.BusinessRuleException;
import ma.youcode.affiliatelink.common.security.AuthenticatedUser;
import ma.youcode.affiliatelink.security.JwtAuthenticationFilter;
import ma.youcode.affiliatelink.security.SecurityConfig;
import ma.youcode.affiliatelink.security.dto.AuthResponse;
import ma.youcode.affiliatelink.security.dto.RegisterResponse;
import ma.youcode.affiliatelink.security.service.AuthService;
import ma.youcode.affiliatelink.security.service.JwtService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AuthController.class)
@Import({SecurityConfig.class, JwtAuthenticationFilter.class, JwtService.class})
@DisplayName("Security Module: AuthController Web Slice Tests (@WebMvcTest)")
class AuthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private UserDetailsService userDetailsService;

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

    @Test
    @DisplayName("POST /api/auth/login - Should return 200 with accessToken and refreshToken")
    void shouldLoginAndReturnTokens() throws Exception {
        AuthResponse response = new AuthResponse("jwt-token", "refresh-uuid", "Bearer", 900L);
        when(authService.login(any())).thenReturn(response);

        String body = """
                {
                  "email": "sara@example.com",
                  "password": "Password123!"
                }
                """;

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("jwt-token"))
                .andExpect(jsonPath("$.refreshToken").value("refresh-uuid"))
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(900));
    }

    @Test
    @DisplayName("POST /api/auth/login - Should return 401 with uniform message on bad credentials")
    void shouldReturn401OnBadCredentials() throws Exception {
        when(authService.login(any())).thenThrow(new BadCredentialsException("Bad credentials"));

        String body = """
                {
                  "email": "sara@example.com",
                  "password": "WrongPassword!"
                }
                """;

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Invalid email or password"))
                .andExpect(jsonPath("$.accessToken").doesNotExist());
    }

    @Test
    @DisplayName("POST /api/auth/login - Should return 401 with same message when account is suspended")
    void shouldReturn401WhenSuspended() throws Exception {
        when(authService.login(any())).thenThrow(new LockedException("User account is locked"));

        String body = """
                {
                  "email": "suspended@example.com",
                  "password": "Password123!"
                }
                """;

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Invalid email or password"))
                .andExpect(jsonPath("$.accessToken").doesNotExist());
    }

    @Test
    @DisplayName("Protected route without Authorization header - Should return 401")
    void shouldReturn401WithoutAuthorizationHeader() throws Exception {
        mockMvc.perform(get("/api/protected-resource"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Protected route with malformed JWT - Should return 401")
    void shouldReturn401WithMalformedJwt() throws Exception {
        mockMvc.perform(get("/api/protected-resource")
                        .header("Authorization", "Bearer malformed.jwt.token"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Protected route with valid JWT - Should pass SecurityFilterChain (not 401)")
    void shouldAllowProtectedRouteWithValidJwt() throws Exception {
        UserDetails user = User.withUsername("sara@example.com")
                .password("encoded")
                .roles("PUBLISHER")
                .build();
        when(userDetailsService.loadUserByUsername("sara@example.com")).thenReturn(user);

        String token = jwtService.generateAccessToken(2L, "sara@example.com", Role.PUBLISHER);

        mockMvc.perform(get("/api/protected-resource")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("POST /api/auth/refresh - Should return 200 with rotated tokens")
    void shouldRefreshAndReturnNewTokens() throws Exception {
        AuthResponse response = new AuthResponse("new-jwt", "new-refresh-uuid", "Bearer", 900L);
        when(authService.refresh(any())).thenReturn(response);

        String body = """
                {
                  "refreshToken": "old-refresh-uuid"
                }
                """;

        mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("new-jwt"))
                .andExpect(jsonPath("$.refreshToken").value("new-refresh-uuid"));
    }

    @Test
    @DisplayName("POST /api/auth/refresh - Should return 401 when refresh token is invalid/revoked/expired")
    void shouldReturn401WhenRefreshInvalid() throws Exception {
        when(authService.refresh(any())).thenThrow(new BadCredentialsException("Invalid refresh token"));

        String body = """
                {
                  "refreshToken": "revoked-uuid"
                }
                """;

        mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Invalid email or password"));
    }

    @Test
    @DisplayName("POST /api/auth/logout - Should return 204 No Content")
    void shouldLogoutAndReturn204() throws Exception {
        String body = """
                {
                  "refreshToken": "active-refresh-uuid"
                }
                """;

        mockMvc.perform(post("/api/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("POST /api/auth/logout - Should return 400 when refreshToken is blank")
    void shouldReturn400WhenLogoutTokenBlank() throws Exception {
        String body = """
                {
                  "refreshToken": ""
                }
                """;

        mockMvc.perform(post("/api/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("GET /api/auth/me - Should return 200 with current user info when authenticated")
    void shouldReturnCurrentUserWhenAuthenticated() throws Exception {
        AuthenticatedUser principal = new AuthenticatedUser(10L, "amine@pub.ma", "", Role.PUBLISHER, true);

        mockMvc.perform(get("/api/auth/me").with(user(principal)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(10))
                .andExpect(jsonPath("$.email").value("amine@pub.ma"))
                .andExpect(jsonPath("$.role").value("PUBLISHER"))
                .andExpect(jsonPath("$.active").value(true));
    }

    @Test
    @DisplayName("GET /api/auth/me - Should return 401 when unauthenticated")
    void shouldReturn401OnMeWhenUnauthenticated() throws Exception {
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized());
    }
}
