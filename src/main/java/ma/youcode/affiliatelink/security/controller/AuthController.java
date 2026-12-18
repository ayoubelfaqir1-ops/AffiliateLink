package ma.youcode.affiliatelink.security.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import ma.youcode.affiliatelink.common.security.AuthenticatedUser;
import ma.youcode.affiliatelink.security.dto.*;
import ma.youcode.affiliatelink.security.service.AuthService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    
    @PostMapping("/register/advertiser")
    public ResponseEntity<RegisterResponse> registerAdvertiser(
            @Valid @RequestBody RegisterAdvertiserRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(authService.registerAdvertiser(request));
    }

    @PostMapping("/register/publisher")
    public ResponseEntity<RegisterResponse> registerPublisher(
            @Valid @RequestBody RegisterPublisherRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(authService.registerPublisher(request));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(
            @Valid @RequestBody LoginRequest request
    ) {
        return ResponseEntity.ok(authService.login(request));
    }

    @PostMapping("/refresh")
    public ResponseEntity<AuthResponse> refresh(
            @Valid @RequestBody RefreshTokenRequest request
    ) {
        return ResponseEntity.ok(authService.refresh(request));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @Valid @RequestBody RefreshTokenRequest request
    ) {
        authService.logout(request);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    public ResponseEntity<CurrentUserResponse> me(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        return ResponseEntity.ok(new CurrentUserResponse(
                currentUser.id(),
                currentUser.email(),
                currentUser.role(),
                currentUser.isAccountNonLocked()
        ));
    }
}
