package ma.youcode.affiliatelink.profile.service;

import lombok.RequiredArgsConstructor;
import ma.youcode.affiliatelink.common.exception.BusinessRuleException;
import ma.youcode.affiliatelink.profile.api.ProfileRegistrationApi;
import ma.youcode.affiliatelink.profile.api.RegisterAdvertiserCommand;
import ma.youcode.affiliatelink.profile.api.RegisterPublisherCommand;
import ma.youcode.affiliatelink.profile.api.RegisteredProfileDto;
import ma.youcode.affiliatelink.profile.entity.Advertiser;
import ma.youcode.affiliatelink.profile.entity.Profile;
import ma.youcode.affiliatelink.profile.entity.Publisher;
import ma.youcode.affiliatelink.profile.repository.AdvertiserRepository;
import ma.youcode.affiliatelink.profile.repository.ProfileRepository;
import ma.youcode.affiliatelink.profile.repository.PublisherRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ProfileRegistrationApiImpl implements ProfileRegistrationApi {

    private final ProfileRepository profileRepository;
    private final AdvertiserRepository advertiserRepository;
    private final PublisherRepository publisherRepository;

    @Override
    @Transactional
    public RegisteredProfileDto registerAdvertiser(RegisterAdvertiserCommand command) {
        ensureEmailAvailable(command.email());

        Advertiser advertiser = new Advertiser(
                command.email(),
                command.companyName(),
                command.sector(),
                command.website()
        );
        advertiser.assignEncodedPassword(command.encodedPassword());

        return toRegisteredProfileDto(advertiserRepository.save(advertiser));
    }

    @Override
    @Transactional
    public RegisteredProfileDto registerPublisher(RegisterPublisherCommand command) {
        ensureEmailAvailable(command.email());

        Publisher publisher = new Publisher(
                command.email(),
                command.firstName(),
                command.lastName(),
                command.niche(),
                command.bio(),
                command.country()
        );
        publisher.assignEncodedPassword(command.encodedPassword());

        return toRegisteredProfileDto(publisherRepository.save(publisher));
    }

    private void ensureEmailAvailable(String email) {
        if (profileRepository.existsByEmail(email)) {
            throw new BusinessRuleException("Email is already in use");
        }
    }

    private RegisteredProfileDto toRegisteredProfileDto(Profile profile) {
        return new RegisteredProfileDto(
                profile.getId(),
                profile.getEmail(),
                profile.getRole(),
                profile.getStatus().name(),
                profile.getCreatedAt()
        );
    }
}
