package ma.youcode.affiliatelink.security.service;

import ma.youcode.affiliatelink.common.enums.Role;
import ma.youcode.affiliatelink.security.JwtProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Security Module: JwtService Unit Tests")
class JwtServiceTest {

    private JwtService jwtService;

    @BeforeEach
    void setUp() {
        JwtProperties properties = new JwtProperties(
                "test-only-jwt-secret-key-with-at-least-256-bits-for-hs256",
                900_000L,
                604_800_000L
        );
        jwtService = new JwtService(properties);
    }

    @Test
    @DisplayName("generateAccessToken - Should generate valid JWT containing subject email")
    void shouldGenerateValidAccessToken() {
        String token = jwtService.generateAccessToken(1L, "sara@example.com", Role.PUBLISHER);
        UserDetails user = User.withUsername("sara@example.com").password("encoded").roles("PUBLISHER").build();

        assertThat(token).isNotBlank();
        assertThat(jwtService.extractEmail(token)).isEqualTo("sara@example.com");
        assertThat(jwtService.isTokenValid(token, user)).isTrue();
        assertThat(jwtService.getAccessExpirationSeconds()).isEqualTo(900L);
    }
}
