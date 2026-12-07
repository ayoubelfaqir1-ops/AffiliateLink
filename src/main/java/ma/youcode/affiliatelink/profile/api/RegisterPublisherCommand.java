package ma.youcode.affiliatelink.profile.api;

import ma.youcode.affiliatelink.common.enums.Niche;

public record RegisterPublisherCommand(
        String email,
        String encodedPassword,
        String firstName,
        String lastName,
        Niche niche,
        String bio,
        String country
) {
}
