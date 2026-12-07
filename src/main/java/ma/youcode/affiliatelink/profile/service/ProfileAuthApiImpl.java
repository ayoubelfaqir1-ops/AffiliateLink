package ma.youcode.affiliatelink.profile.service;

import lombok.RequiredArgsConstructor;
import ma.youcode.affiliatelink.profile.api.ProfileAuthApi;
import ma.youcode.affiliatelink.profile.api.ProfileAuthDto;
import ma.youcode.affiliatelink.profile.entity.Profile;
import ma.youcode.affiliatelink.profile.repository.ProfileRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProfileAuthApiImpl implements ProfileAuthApi {

    private final ProfileRepository profileRepository;

    @Override
    public Optional<ProfileAuthDto> findByEmail(String email) {
        return profileRepository.findByEmail(email).map(this::toProfileAuthDto);
    }

    @Override
    public Optional<ProfileAuthDto> findById(Long id) {
        return profileRepository.findById(id).map(this::toProfileAuthDto);
    }

    private ProfileAuthDto toProfileAuthDto(Profile profile) {
        return new ProfileAuthDto(
                profile.getId(),
                profile.getEmail(),
                profile.getPassword(),
                profile.getRole(),
                profile.getStatus().name()
        );
    }
}
