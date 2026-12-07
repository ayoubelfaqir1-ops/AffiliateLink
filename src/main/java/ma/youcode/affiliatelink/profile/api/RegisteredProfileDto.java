package ma.youcode.affiliatelink.profile.api;

import ma.youcode.affiliatelink.common.enums.Role;

import java.time.LocalDateTime;

public record RegisteredProfileDto(
        Long id,
        String email,
        Role role,
        String status,
        LocalDateTime createdAt
) {
}
