package vn.ptit.snapvocab.pronunciation.repository;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import vn.ptit.snapvocab.pronunciation.domain.PronunciationLesson;

@Repository
public interface PronunciationLessonRepository extends JpaRepository<PronunciationLesson, Long> {

	Optional<PronunciationLesson> findByCode(String code);

	@Query("""
			SELECT l FROM PronunciationLesson l
			JOIN FETCH l.unit u
			ORDER BY u.sortOrder ASC, l.sortOrder ASC, l.id ASC
			""")
	List<PronunciationLesson> findAllWithUnitOrdered();
}

