package vn.ptit.snapvocab.vocab.repository;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import vn.ptit.snapvocab.vocab.domain.Collection;
import vn.ptit.snapvocab.vocab.domain.enumeration.CollectionType;

@Repository
public interface CollectionRepository extends JpaRepository<Collection, Long> {

	List<Collection> findByType(CollectionType type);

	List<Collection> findByOwnerId(Long ownerId);

	@Query("SELECT c FROM Collection c WHERE c.type = :type OR c.owner.id = :ownerId")
	List<Collection> findByTypeOrOwnerId(@Param("type") CollectionType type, @Param("ownerId") Long ownerId);

	boolean existsByNameAndType(String name, CollectionType type);

	boolean existsByNameAndOwnerId(String name, Long ownerId);

	// WI-NF-01: every write of study data for the collection takes a shared lock on the collection row (daily cards,
	// daily progress, study settings: foreign keys) or on one of its item rows (FSRS cards, daily cards: foreign keys;
	// quiz creation: explicit). The delete holds both kinds exclusively, so the learner reads below need no locks.
	// NOWAIT: a review takes the two in either order, so waiting for one while holding the other could deadlock.

	@Query(value = "SELECT id FROM collections WHERE id = :collectionId FOR UPDATE NOWAIT", nativeQuery = true)
	List<Long> lockForDelete(@Param("collectionId") Long collectionId);

	@Query(value = """
			SELECT ti.id FROM topic_items ti JOIN topics t ON t.id = ti.topic_id
			WHERE t.collection_id = :collectionId FOR UPDATE NOWAIT""", nativeQuery = true)
	List<Long> lockItemsForDelete(@Param("collectionId") Long collectionId);

	/** Topics too, including empty ones: an item added to an unlocked empty topic would escape the item lock. */
	@Query(value = "SELECT id FROM topics WHERE collection_id = :collectionId FOR UPDATE NOWAIT", nativeQuery = true)
	List<Long> lockTopicsForDelete(@Param("collectionId") Long collectionId);

	@Query(value = """
			SELECT f.user_id FROM fsrs_records f
			JOIN topic_items ti ON ti.id = f.topic_item_id JOIN topics t ON t.id = ti.topic_id
			WHERE t.collection_id = :collectionId""", nativeQuery = true)
	List<Long> findFsrsLearners(@Param("collectionId") Long collectionId);

	@Query(value = "SELECT user_id FROM study_daily_cards WHERE collection_id = :collectionId", nativeQuery = true)
	List<Long> findDailyCardLearners(@Param("collectionId") Long collectionId);

	@Query(value = "SELECT user_id FROM study_daily_progress WHERE collection_id = :collectionId", nativeQuery = true)
	List<Long> findDailyProgressLearners(@Param("collectionId") Long collectionId);

	@Query(value = "SELECT user_id FROM collection_study_settings WHERE collection_id = :collectionId", nativeQuery = true)
	List<Long> findStudySettingsLearners(@Param("collectionId") Long collectionId);

	/** Quizzes on the collection's topics, or holding a question built from one of its items. */
	@Query(value = """
			SELECT q.user_id FROM quizzes q JOIN topics t ON t.id = q.topic_id WHERE t.collection_id = :collectionId
			UNION
			SELECT q.user_id FROM quiz_questions qq JOIN quizzes q ON q.id = qq.quiz_id
			JOIN topic_items ti ON ti.id = qq.topic_item_id JOIN topics t ON t.id = ti.topic_id
			WHERE t.collection_id = :collectionId""", nativeQuery = true)
	List<Long> findQuizLearners(@Param("collectionId") Long collectionId);

	/** Quiz questions built from the collection's items, including any whose quiz row is gone (no learner known). */
	@Query(value = """
			SELECT COUNT(*) FROM quiz_questions qq
			JOIN topic_items ti ON ti.id = qq.topic_item_id JOIN topics t ON t.id = ti.topic_id
			WHERE t.collection_id = :collectionId""", nativeQuery = true)
	long countQuizQuestions(@Param("collectionId") Long collectionId);

	Optional<Collection> findFirstByNameAndOwnerId(String name, Long ownerId);
}

