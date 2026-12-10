package vn.ptit.snapvocab.shop.repository;

import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import vn.ptit.snapvocab.shop.domain.BoosterActivation;

@Repository
public interface BoosterActivationRepository extends JpaRepository<BoosterActivation, Long> {

	/** Booster còn chạy khi expiresAt sau hiện tại. Theo quy tắc mỗi user có tối đa một booster đang hoạt động. */
	Optional<BoosterActivation> findFirstByUserIdAndExpiresAtAfterOrderByExpiresAtDesc(Long userId, Instant now);

	Optional<BoosterActivation> findByUserIdAndIdempotencyKey(Long userId, String idempotencyKey);
}
