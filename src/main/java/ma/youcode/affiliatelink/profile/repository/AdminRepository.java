package ma.youcode.affiliatelink.profile.repository;

import ma.youcode.affiliatelink.profile.entity.Admin;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AdminRepository extends JpaRepository<Admin, Long> {
}
