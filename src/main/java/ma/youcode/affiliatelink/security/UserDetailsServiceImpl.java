package ma.youcode.affiliatelink.security;

import lombok.RequiredArgsConstructor;
import ma.youcode.affiliatelink.profile.api.ProfileAuthApi;
import ma.youcode.affiliatelink.profile.api.ProfileAuthDto;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class UserDetailsServiceImpl implements UserDetailsService {

    private final ProfileAuthApi profileAuthApi;

    @Override
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        ProfileAuthDto profile = profileAuthApi.findByEmail(email)
                .orElseThrow(() -> new UsernameNotFoundException("Invalid credentials"));

        return User.builder()
                .username(profile.email())
                .password(profile.password() != null ? profile.password() : "")
                .authorities(List.of(new SimpleGrantedAuthority("ROLE_" + profile.role().name())))
                .accountLocked("SUSPENDED".equals(profile.status()))
                .build();
    }
}
