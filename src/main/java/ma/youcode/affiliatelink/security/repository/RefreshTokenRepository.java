package ma.youcode.affiliatelink.security.repository;

import ma.youcode.affiliatelink.security.entity.RefreshToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    Optional<RefreshToken> findByToken(String token);

    @Modifying
    @Query("UPDATE RefreshToken rt SET rt.revoked = true WHERE rt.profileId = :profileId AND rt.revoked = false")
    void revokeAllActiveByProfileId(Long profileId);
}
