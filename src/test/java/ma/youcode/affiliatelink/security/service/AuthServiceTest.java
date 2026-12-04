package ma.youcode.affiliatelink.security.service;

import ma.youcode.affiliatelink.common.enums.Niche;
import ma.youcode.affiliatelink.common.enums.Role;
import ma.youcode.affiliatelink.common.exception.BusinessRuleException;
import ma.youcode.affiliatelink.profile.api.ProfileRegistrationApi;
import ma.youcode.affiliatelink.profile.api.RegisterAdvertiserCommand;
import ma.youcode.affiliatelink.profile.api.RegisterPublisherCommand;
import ma.youcode.affiliatelink.profile.api.RegisteredProfileDto;
import ma.youcode.affiliatelink.security.dto.RegisterAdvertiserRequest;
import ma.youcode.affiliatelink.security.dto.RegisterPublisherRequest;
import ma.youcode.affiliatelink.security.dto.RegisterResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("Security Module: AuthService Unit Tests")
class AuthServiceTest {

    @Mock
    private ProfileRegistrationApi profileRegistrationApi;

    @Mock
    private PasswordEncoder passwordEncoder;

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
}
