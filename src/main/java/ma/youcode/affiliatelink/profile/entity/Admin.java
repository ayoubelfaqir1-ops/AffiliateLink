package ma.youcode.affiliatelink.profile.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import ma.youcode.affiliatelink.common.enums.Role;
import ma.youcode.affiliatelink.profile.entity.enums.ProfileStatus;

@Entity
@Table(name = "profile_admins")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Admin extends Profile {

    public Admin(String email) {
        super(email, Role.ADMIN);
        changeStatus(ProfileStatus.ACTIVE);
    }
}
