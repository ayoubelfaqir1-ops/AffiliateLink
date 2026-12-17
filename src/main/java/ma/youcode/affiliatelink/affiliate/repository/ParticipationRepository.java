package ma.youcode.affiliatelink.affiliate.repository;

import ma.youcode.affiliatelink.affiliate.entity.Participation;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface ParticipationRepository extends JpaRepository<Participation, Long> {

    boolean existsByPublisherIdAndCampaignId(Long publisherId, Long campaignId);

    boolean existsByCode(String code);

    Optional<Participation> findByCode(String code);

    Page<Participation> findByPublisherId(Long publisherId, Pageable pageable);

    @Modifying
    @Query("UPDATE Participation p SET p.active = false WHERE p.campaignId = :campaignId AND p.active = true")
    int deactivateByCampaignId(@Param("campaignId") Long campaignId);

    @Modifying
    @Query("UPDATE Participation p SET p.active = true WHERE p.campaignId = :campaignId AND p.active = false")
    int reactivateByCampaignId(@Param("campaignId") Long campaignId);
}
