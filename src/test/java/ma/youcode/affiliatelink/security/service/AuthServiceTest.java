package ma.youcode.affiliatelink.security.service;

import ma.youcode.affiliatelink.common.enums.Niche;
import ma.youcode.affiliatelink.common.enums.Role;
import ma.youcode.affiliatelink.common.exception.BusinessRuleException;
import ma.youcode.affiliatelink.profile.api.ProfileAuthApi;
import ma.youcode.affiliatelink.profile.api.ProfileAuthDto;
import ma.youcode.affiliatelink.profile.api.ProfileRegistrationApi;
import ma.youcode.affiliatelink.profile.api.RegisterAdvertiserCommand;
import ma.youcode.affiliatelink.profile.api.RegisterPublisherCommand;
import ma.youcode.affiliatelink.profile.api.RegisteredProfileDto;
import ma.youcode.affiliatelink.security.JwtProperties;
import ma.youcode.affiliatelink.security.dto.AuthResponse;
import ma.youcode.affiliatelink.security.dto.LoginRequest;
import ma.youcode.affiliatelink.security.dto.RefreshTokenRequest;
import ma.youcode.affiliatelink.security.dto.RegisterAdvertiserRequest;
import ma.youcode.affiliatelink.security.dto.RegisterPublisherRequest;
import ma.youcode.affiliatelink.security.dto.RegisterResponse;
import ma.youcode.affiliatelink.security.entity.RefreshToken;
import ma.youcode.affiliatelink.security.repository.RefreshTokenRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("Security Module: AuthService Unit Tests")
class AuthServiceTest {

    @Mock
    private ProfileRegistrationApi profileRegistrationApi;

    @Mock
    private ProfileAuthApi profileAuthApi;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private AuthenticationManager authenticationManager;

    @Mock
    private JwtService jwtService;

    @Mock
    private JwtProperties jwtProperties;

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @InjectMocks
    private AuthService authService;

    @Test
    @DisplayName("registerAdvertiser - Should encode password and return RegisterResponse with ADVERTISER role")
    void shouldEncodePasswordAndRegisterAdvertiser() {
        RegisterAdvertiserRequest request = new RegisterAdvertiserRequest(
                "adv@example.com",
                "Secret123!",
                "Acme Corp",
                "Tech",
                "https://acme.example.com"
        );
        RegisteredProfileDto saved = new RegisteredProfileDto(
                1L, "adv@example.com", Role.ADVERTISER, "PENDING", LocalDateTime.now()
        );

        when(passwordEncoder.encode("Secret123!")).thenReturn("$2a$10$encodedHash");
        when(profileRegistrationApi.registerAdvertiser(any())).thenReturn(saved);

        RegisterResponse response = authService.registerAdvertiser(request);

        ArgumentCaptor<RegisterAdvertiserCommand> captor = ArgumentCaptor.forClass(RegisterAdvertiserCommand.class);
        verify(profileRegistrationApi).registerAdvertiser(captor.capture());

        assertThat(captor.getValue().encodedPassword()).isEqualTo("$2a$10$encodedHash");
        assertThat(response.id()).isEqualTo(1L);
        assertThat(response.role()).isEqualTo(Role.ADVERTISER);
        assertThat(response.email()).isEqualTo("adv@example.com");
    }

    @Test
    @DisplayName("registerPublisher - Should encode password and return RegisterResponse with PUBLISHER role")
    void shouldEncodePasswordAndRegisterPublisher() {
        RegisterPublisherRequest request = new RegisterPublisherRequest(
                "pub@example.com",
                "Secret123!",
                "Sara",
                "Benali",
                Niche.TECH,
                "Tech creator",
                "Morocco"
        );
        RegisteredProfileDto saved = new RegisteredProfileDto(
                2L, "pub@example.com", Role.PUBLISHER, "PENDING", LocalDateTime.now()
        );

        when(passwordEncoder.encode("Secret123!")).thenReturn("$2a$10$encodedHash");
        when(profileRegistrationApi.registerPublisher(any())).thenReturn(saved);

        RegisterResponse response = authService.registerPublisher(request);

        ArgumentCaptor<RegisterPublisherCommand> captor = ArgumentCaptor.forClass(RegisterPublisherCommand.class);
        verify(profileRegistrationApi).registerPublisher(captor.capture());

        assertThat(captor.getValue().encodedPassword()).isEqualTo("$2a$10$encodedHash");
        assertThat(response.id()).isEqualTo(2L);
        assertThat(response.role()).isEqualTo(Role.PUBLISHER);
    }

    @Test
    @DisplayName("registerAdvertiser - Should propagate BusinessRuleException when email already exists")
    void shouldPropagateConflictWhenEmailExists() {
        RegisterAdvertiserRequest request = new RegisterAdvertiserRequest(
                "dup@example.com",
                "Secret123!",
                "Acme Corp",
                "Tech",
                "https://acme.example.com"
        );

        when(passwordEncoder.encode("Secret123!")).thenReturn("$2a$10$encodedHash");
        when(profileRegistrationApi.registerAdvertiser(any()))
                .thenThrow(new BusinessRuleException("Email is already in use"));

        assertThatThrownBy(() -> authService.registerAdvertiser(request))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage("Email is already in use");
    }

    @Test
    @DisplayName("login - Should authenticate, save refresh token, and return AuthResponse")
    void shouldAuthenticateAndReturnTokens() {
        LoginRequest request = new LoginRequest("sara@example.com", "Secret123!");
        ProfileAuthDto profile = new ProfileAuthDto(2L, "sara@example.com", "$2a$10$hash", Role.PUBLISHER, "ACTIVE");

        when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
                .thenReturn(new UsernamePasswordAuthenticationToken("sara@example.com", null));
        when(profileAuthApi.findByEmail("sara@example.com")).thenReturn(Optional.of(profile));
        when(jwtService.generateAccessToken(2L, "sara@example.com", Role.PUBLISHER)).thenReturn("jwt-access-token");
        when(jwtService.getAccessExpirationSeconds()).thenReturn(900L);
        when(jwtProperties.refreshExpirationMs()).thenReturn(604_800_000L);

        AuthResponse response = authService.login(request);

        ArgumentCaptor<RefreshToken> tokenCaptor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(refreshTokenRepository).save(tokenCaptor.capture());

        assertThat(response.accessToken()).isEqualTo("jwt-access-token");
        assertThat(response.refreshToken()).isNotBlank();
        assertThat(response.tokenType()).isEqualTo("Bearer");
        assertThat(response.expiresIn()).isEqualTo(900L);
        assertThat(tokenCaptor.getValue().getProfileId()).isEqualTo(2L);
        assertThat(tokenCaptor.getValue().isRevoked()).isFalse();
    }

    @Test
    @DisplayName("login - Should not issue or save any token when account is suspended")
    void shouldSaveNoTokenWhenAccountSuspended() {
        LoginRequest request = new LoginRequest("suspended@example.com", "Secret123!");

        when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
                .thenThrow(new LockedException("User account is locked"));

        assertThatThrownBy(() -> authService.login(request))
                .isInstanceOf(LockedException.class);

        verifyNoInteractions(refreshTokenRepository, jwtService);
    }

    @Test
    @DisplayName("refresh - Should revoke old token, rotate, and return new AuthResponse")
    void shouldRotateRefreshTokenWhenValid() {
        RefreshToken existing = new RefreshToken("old-refresh-token", 2L, LocalDateTime.now().plusDays(7));
        ProfileAuthDto profile = new ProfileAuthDto(2L, "sara@example.com", "$2a$10$hash", Role.PUBLISHER, "ACTIVE");

        when(refreshTokenRepository.findByToken("old-refresh-token")).thenReturn(Optional.of(existing));
        when(profileAuthApi.findById(2L)).thenReturn(Optional.of(profile));
        when(jwtService.generateAccessToken(2L, "sara@example.com", Role.PUBLISHER)).thenReturn("new-jwt-token");
        when(jwtService.getAccessExpirationSeconds()).thenReturn(900L);
        when(jwtProperties.refreshExpirationMs()).thenReturn(604_800_000L);

        AuthResponse response = authService.refresh(new RefreshTokenRequest("old-refresh-token"));

        assertThat(existing.isRevoked()).isTrue();
        assertThat(response.accessToken()).isEqualTo("new-jwt-token");
        assertThat(response.refreshToken()).isNotEqualTo("old-refresh-token");
        verify(refreshTokenRepository).save(any(RefreshToken.class));
    }

    @Test
    @DisplayName("refresh - Should reject expired refresh token with BadCredentialsException")
    void shouldRejectExpiredRefreshToken() {
        RefreshToken expired = new RefreshToken("expired-token", 2L, LocalDateTime.now().minusMinutes(1));
        when(refreshTokenRepository.findByToken("expired-token")).thenReturn(Optional.of(expired));

        assertThatThrownBy(() -> authService.refresh(new RefreshTokenRequest("expired-token")))
                .isInstanceOf(BadCredentialsException.class);

        verifyNoInteractions(jwtService);
    }

    @Test
    @DisplayName("refresh - Should revoke all active tokens when revoked refresh token is replayed")
    void shouldRevokeAllTokensWhenRevokedTokenReplayed() {
        RefreshToken revoked = new RefreshToken("reused-token", 2L, LocalDateTime.now().plusDays(7));
        revoked.revoke();
        when(refreshTokenRepository.findByToken("reused-token")).thenReturn(Optional.of(revoked));

        assertThatThrownBy(() -> authService.refresh(new RefreshTokenRequest("reused-token")))
                .isInstanceOf(BadCredentialsException.class);

        verify(refreshTokenRepository).revokeAllActiveByProfileId(2L);
        verifyNoInteractions(jwtService);
    }

    @Test
    @DisplayName("refresh - Should reject and revoke all tokens when profile is suspended")
    void shouldRejectRefreshWhenProfileSuspended() {
        RefreshToken existing = new RefreshToken("valid-token", 2L, LocalDateTime.now().plusDays(7));
        ProfileAuthDto suspended = new ProfileAuthDto(2L, "sara@example.com", "$2a$10$hash", Role.PUBLISHER, "SUSPENDED");

        when(refreshTokenRepository.findByToken("valid-token")).thenReturn(Optional.of(existing));
        when(profileAuthApi.findById(2L)).thenReturn(Optional.of(suspended));

        assertThatThrownBy(() -> authService.refresh(new RefreshTokenRequest("valid-token")))
                .isInstanceOf(LockedException.class);

        verify(refreshTokenRepository).revokeAllActiveByProfileId(2L);
        verifyNoInteractions(jwtService);
    }

    @Test
    @DisplayName("logout - Should revoke active refresh token")
    void shouldRevokeTokenOnLogout() {
        RefreshToken active = new RefreshToken("active-token", 2L, LocalDateTime.now().plusDays(7));
        when(refreshTokenRepository.findByToken("active-token")).thenReturn(Optional.of(active));

        authService.logout(new RefreshTokenRequest("active-token"));

        assertThat(active.isRevoked()).isTrue();
    }

    @Test
    @DisplayName("logout - Should be idempotent when token is already revoked or missing (no 500)")
    void shouldBeIdempotentWhenTokenAlreadyRevokedOrMissing() {
        RefreshToken alreadyRevoked = new RefreshToken("revoked-token", 2L, LocalDateTime.now().plusDays(7));
        alreadyRevoked.revoke();

        when(refreshTokenRepository.findByToken("revoked-token")).thenReturn(Optional.of(alreadyRevoked));
        when(refreshTokenRepository.findByToken("unknown-token")).thenReturn(Optional.empty());

        authService.logout(new RefreshTokenRequest("revoked-token"));
        authService.logout(new RefreshTokenRequest("unknown-token"));

        assertThat(alreadyRevoked.isRevoked()).isTrue();
    }
}
