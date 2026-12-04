package ma.youcode.affiliatelink.profile.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import ma.youcode.affiliatelink.common.enums.Role;
import ma.youcode.affiliatelink.common.exception.BusinessRuleException;
import ma.youcode.affiliatelink.profile.entity.enums.ProfileStatus;

import java.time.LocalDateTime;

@Entity
@Table(name = "profile_profiles")
@Inheritance(strategy = InheritanceType.JOINED)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public abstract class Profile {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String email;

    @Column(name = "password")
    private String password;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 20)
    private Role role;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ProfileStatus status = ProfileStatus.PENDING;

    @Column(nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    protected Profile(String email, Role role) {
        this.email = email;
        this.role = role;
    }

    protected Profile(String email, String password, Role role) {
        this.email = email;
        this.password = password;
        this.role = role;
    }

    public void assignEncodedPassword(String encodedPassword) {
        this.password = encodedPassword;
    }

    public void changeStatus(ProfileStatus target) {
        if (!status.canTransitionTo(target)) {
            throw new BusinessRuleException(
                "Transition " + status + " -> " + target + " is not allowed");
        }
        this.status = target;
    }

}
