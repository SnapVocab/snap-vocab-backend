package vn.ptit.snapvocab.user.repository;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import vn.ptit.snapvocab.user.domain.Level;

@Repository
public interface LevelRepository extends JpaRepository<Level, Integer> {

	Optional<Level> findFirstByRequiredExpLessThanEqualOrderByRequiredExpDesc(Long exp);

	Optional<Level> findFirstByRequiredExpGreaterThanOrderByRequiredExpAsc(Long exp);

	Optional<Level> findByLevelNumber(Integer levelNumber);

	List<Level> findAllByOrderByLevelNumberAsc();

	/** Levels reached by going from {@code before} XP to {@code after} XP. */
	List<Level> findByRequiredExpGreaterThanAndRequiredExpLessThanEqualOrderByLevelNumberAsc(Long before, Long after);
}
