package ma.youcode.affiliatelink.profile.api;

public record RegisterAdvertiserCommand(
        String email,
        String encodedPassword,
        String companyName,
        String sector,
        String website
) {
}
