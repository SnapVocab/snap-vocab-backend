package vn.ptit.snapvocab.pronunciation.repository;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import vn.ptit.snapvocab.pronunciation.domain.PronunciationUnit;

@Repository
public interface PronunciationUnitRepository extends JpaRepository<PronunciationUnit, Long> {

	Optional<PronunciationUnit> findByCode(String code);

	List<PronunciationUnit> findAllByOrderBySortOrderAscIdAsc();
}

