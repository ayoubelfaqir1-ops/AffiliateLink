package ma.youcode.affiliatelink.security.dto;

import ma.youcode.affiliatelink.common.enums.Role;

/**
 * Authenticated user profile summary for frontend session & role-based routing.
 */
public record CurrentUserResponse(
        Long id,
        String email,
        Role role,
        boolean active
) {}
