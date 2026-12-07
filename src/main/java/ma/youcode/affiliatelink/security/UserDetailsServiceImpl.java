package ma.youcode.affiliatelink.security;

import lombok.RequiredArgsConstructor;
import ma.youcode.affiliatelink.common.security.AuthenticatedUser;
import ma.youcode.affiliatelink.profile.api.ProfileAuthApi;
import ma.youcode.affiliatelink.profile.api.ProfileAuthDto;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class UserDetailsServiceImpl implements UserDetailsService {

    private final ProfileAuthApi profileAuthApi;

    @Override
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        ProfileAuthDto profile = profileAuthApi.findByEmail(email)
                .orElseThrow(() -> new UsernameNotFoundException("Invalid credentials"));

        return new AuthenticatedUser(
                profile.id(),
                profile.email(),
                profile.password() != null ? profile.password() : "",
                profile.role(),
                !"SUSPENDED".equals(profile.status())
        );
    }
}
