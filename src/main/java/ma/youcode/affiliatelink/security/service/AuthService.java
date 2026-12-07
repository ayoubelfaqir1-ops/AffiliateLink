package ma.youcode.affiliatelink.security.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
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
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class AuthService {

    private final ProfileRegistrationApi profileRegistrationApi;
    private final ProfileAuthApi profileAuthApi;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final JwtProperties jwtProperties;
    private final RefreshTokenRepository refreshTokenRepository;

    public RegisterResponse registerAdvertiser(RegisterAdvertiserRequest request) {
        String encodedPassword = passwordEncoder.encode(request.password());

        RegisterAdvertiserCommand command = new RegisterAdvertiserCommand(
                request.email(),
                encodedPassword,
                request.companyName(),
                request.sector(),
                request.website()
        );

        RegisteredProfileDto saved = profileRegistrationApi.registerAdvertiser(command);
        log.info("Registered new profile id={} role={}", saved.id(), saved.role());
        return toRegisterResponse(saved);
    }

    public RegisterResponse registerPublisher(RegisterPublisherRequest request) {
        String encodedPassword = passwordEncoder.encode(request.password());

        RegisterPublisherCommand command = new RegisterPublisherCommand(
                request.email(),
                encodedPassword,
                request.firstName(),
                request.lastName(),
                request.niche(),
                request.bio(),
                request.country()
        );

        RegisteredProfileDto saved = profileRegistrationApi.registerPublisher(command);
        log.info("Registered new profile id={} role={}", saved.id(), saved.role());
        return toRegisterResponse(saved);
    }

    @Transactional
    public AuthResponse login(LoginRequest request) {
        authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(request.email(), request.password())
        );

        ProfileAuthDto profile = profileAuthApi.findByEmail(request.email())
                .orElseThrow(() -> new BadCredentialsException("Invalid credentials"));

        log.info("Authenticated profile id={} role={}", profile.id(), profile.role());
        return issueTokens(profile);
    }

    @Transactional(noRollbackFor = AuthenticationException.class)
    public AuthResponse refresh(RefreshTokenRequest request) {
        RefreshToken existing = refreshTokenRepository.findByToken(request.refreshToken())
                .orElseThrow(() -> new BadCredentialsException("Invalid refresh token"));

        if (existing.isRevoked()) {
            refreshTokenRepository.revokeAllActiveByProfileId(existing.getProfileId());
            throw new BadCredentialsException("Refresh token has been revoked");
        }

        if (existing.isExpired()) {
            throw new BadCredentialsException("Refresh token has expired");
        }

        ProfileAuthDto profile = profileAuthApi.findById(existing.getProfileId())
                .orElseThrow(() -> new BadCredentialsException("Invalid refresh token"));

        if ("SUSPENDED".equals(profile.status())) {
            refreshTokenRepository.revokeAllActiveByProfileId(profile.id());
            throw new LockedException("Account is suspended");
        }

        existing.revoke();
        log.info("Refreshed session for profile id={} role={}", profile.id(), profile.role());
        return issueTokens(profile);
    }

    @Transactional
    public void logout(RefreshTokenRequest request) {
        refreshTokenRepository.findByToken(request.refreshToken())
                .ifPresent(token -> {
                    if (!token.isRevoked()) {
                        token.revoke();
                        log.info("Logged out profile id={}", token.getProfileId());
                    }
                });
    }

    private AuthResponse issueTokens(ProfileAuthDto profile) {
        String accessToken = jwtService.generateAccessToken(profile.id(), profile.email(), profile.role());
        String refreshTokenValue = UUID.randomUUID().toString();
        LocalDateTime expiresAt = LocalDateTime.now().plus(Duration.ofMillis(jwtProperties.refreshExpirationMs()));

        refreshTokenRepository.save(new RefreshToken(refreshTokenValue, profile.id(), expiresAt));

        return new AuthResponse(
                accessToken,
                refreshTokenValue,
                "Bearer",
                jwtService.getAccessExpirationSeconds()
        );
    }

    private RegisterResponse toRegisterResponse(RegisteredProfileDto dto) {
        return new RegisterResponse(
                dto.id(),
                dto.email(),
                dto.role(),
                dto.status(),
                dto.createdAt()
        );
    }
}
