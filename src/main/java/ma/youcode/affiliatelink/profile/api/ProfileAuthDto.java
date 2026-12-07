package ma.youcode.affiliatelink.profile.api;

import ma.youcode.affiliatelink.common.enums.Role;

public record ProfileAuthDto(
        Long id,
        String email,
        String password,
        Role role,
        String status
) {
}
