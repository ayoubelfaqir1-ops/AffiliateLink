package ma.youcode.affiliatelink.profile.api;

import java.util.Optional;

public interface ProfileAuthApi {
    Optional<ProfileAuthDto> findByEmail(String email);

    Optional<ProfileAuthDto> findById(Long id);
}
