package ma.youcode.affiliatelink.affiliate.repository;

import ma.youcode.affiliatelink.affiliate.entity.Click;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface ClickRepository extends JpaRepository<Click, Long> {

    Optional<Click> findByClickId(UUID clickId);

    boolean existsByParticipationIdAndIpHashAndBillableTrueAndCreatedAtAfter(
            Long participationId,
            String ipHash,
            Instant since
    );
}
