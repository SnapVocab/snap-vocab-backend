package vn.ptit.snapvocab.vocab.repository;

import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import vn.ptit.snapvocab.vocab.domain.FsrsRecord;
import vn.ptit.snapvocab.vocab.domain.enumeration.CardState;

@Repository
public interface FsrsRecordRepository extends JpaRepository<FsrsRecord, Long> {

	long countByUserIdAndStateNot(Long userId, CardState state);

	long countByUserIdAndStateAndStabilityLessThan(Long userId, CardState state, Float stability);

	long countByUserIdAndStateAndStabilityGreaterThanEqual(Long userId, CardState state, Float stability);

	long countByUserIdAndStateNotAndDueLessThanEqual(Long userId, CardState state, LocalDateTime due);

	@Query("""
			SELECT COUNT(fr) FROM FsrsRecord fr
			WHERE fr.user.id = :userId
			  AND fr.state <> :suspended
			  AND (
			    (fr.state IN :learningStates AND fr.lastReview >= :dayStart AND fr.due <= :now)
			    OR ((fr.state NOT IN :learningStates OR fr.lastReview IS NULL OR fr.lastReview < :dayStart) AND fr.due < :dayEnd)
			  )
			""")
	long countDueToday(@Param("userId") Long userId, @Param("suspended") CardState suspended,
			@Param("learningStates") List<CardState> learningStates, @Param("now") LocalDateTime now,
			@Param("dayStart") LocalDateTime dayStart, @Param("dayEnd") LocalDateTime dayEnd);
}
