package ma.youcode.affiliatelink.security.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import ma.youcode.affiliatelink.profile.api.ProfileRegistrationApi;
import ma.youcode.affiliatelink.profile.api.RegisterAdvertiserCommand;
import ma.youcode.affiliatelink.profile.api.RegisterPublisherCommand;
import ma.youcode.affiliatelink.profile.api.RegisteredProfileDto;
import ma.youcode.affiliatelink.security.dto.RegisterAdvertiserRequest;
import ma.youcode.affiliatelink.security.dto.RegisterPublisherRequest;
import ma.youcode.affiliatelink.security.dto.RegisterResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class AuthService {

    private final ProfileRegistrationApi profileRegistrationApi;
    private final PasswordEncoder passwordEncoder;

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
