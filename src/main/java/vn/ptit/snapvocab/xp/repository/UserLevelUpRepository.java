package vn.ptit.snapvocab.xp.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import vn.ptit.snapvocab.xp.domain.UserLevelUp;

@Repository
public interface UserLevelUpRepository extends JpaRepository<UserLevelUp, Long> {

	boolean existsByUserIdAndLevelNumber(Long userId, Integer levelNumber);

	List<UserLevelUp> findByUserIdAndSeenAtIsNullOrderByLevelNumberAsc(Long userId);

	long countByUserIdAndSeenAtIsNull(Long userId);

	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query("update UserLevelUp u set u.seenAt = :now where u.user.id = :userId and u.id in :ids and u.seenAt is null")
	int markSeen(@Param("userId") Long userId, @Param("ids") Collection<Long> ids, @Param("now") Instant now);
}
