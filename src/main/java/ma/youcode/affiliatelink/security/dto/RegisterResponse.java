package ma.youcode.affiliatelink.security.dto;

import ma.youcode.affiliatelink.common.enums.Role;

import java.time.LocalDateTime;

public record RegisterResponse(
        Long id,
        String email,
        Role role,
        String status,
        LocalDateTime createdAt
) {
}
