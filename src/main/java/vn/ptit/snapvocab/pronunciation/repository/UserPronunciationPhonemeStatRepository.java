package vn.ptit.snapvocab.pronunciation.repository;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import vn.ptit.snapvocab.pronunciation.domain.UserPronunciationPhonemeStat;

@Repository
public interface UserPronunciationPhonemeStatRepository extends JpaRepository<UserPronunciationPhonemeStat, Long> {

	Optional<UserPronunciationPhonemeStat> findByUserIdAndPhoneme(Long userId, String phoneme);

	List<UserPronunciationPhonemeStat> findTop5ByUserIdOrderByAvgScoreAscAttemptsCountDesc(Long userId);
}

