package ma.youcode.affiliatelink.profile.api;

public interface ProfileRegistrationApi {

    RegisteredProfileDto registerAdvertiser(RegisterAdvertiserCommand command);

    RegisteredProfileDto registerPublisher(RegisterPublisherCommand command);
}
