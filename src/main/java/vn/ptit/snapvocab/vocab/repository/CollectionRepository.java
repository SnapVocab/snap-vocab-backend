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

	// Luồng ôn và quiz giữ khóa đọc trên bộ từ hoặc thẻ khi ghi dữ liệu, qua khóa ngoại hoặc lệnh khóa trực tiếp.
	// Luồng xóa khóa ghi cả bộ từ, topic và thẻ trước khi dò lịch sử. NOWAIT giúp dừng ngay khi một khóa đang bận.

	/** Lấy khóa ghi trên bộ từ trước khi kiểm tra dữ liệu và xóa. NOWAIT trả lỗi ngay nếu đang có giao dịch giữ khóa. */
	@Query(value = "SELECT id FROM collections WHERE id = :collectionId FOR UPDATE NOWAIT", nativeQuery = true)
	List<Long> lockForDelete(@Param("collectionId") Long collectionId);

	/**
	 * Nối topic để khóa toàn bộ thẻ trong bộ từ. Hạn chế lượt ôn hoặc quiz ghi dữ liệu mới vào thẻ trong lúc kiểm tra xóa.
	 * Dùng NOWAIT để tránh hai luồng giữ một khóa rồi cùng chờ khóa còn lại.
	 */
	@Query(value = """
			SELECT ti.id FROM topic_items ti JOIN topics t ON t.id = ti.topic_id
			WHERE t.collection_id = :collectionId FOR UPDATE NOWAIT""", nativeQuery = true)
	List<Long> lockItemsForDelete(@Param("collectionId") Long collectionId);

	/** Khóa tất cả topic trong bộ, kể cả topic trống. Nhờ đó lượt thêm thẻ mới không chen vào topic chưa có row thẻ để khóa. */
	@Query(value = "SELECT id FROM topics WHERE collection_id = :collectionId FOR UPDATE NOWAIT", nativeQuery = true)
	List<Long> lockTopicsForDelete(@Param("collectionId") Long collectionId);

	/** Đi từ lịch FSRS qua thẻ và topic để tìm user đã có lịch ôn trong bộ từ. Service gộp ID với các nguồn khác. */
	@Query(value = """
			SELECT f.user_id FROM fsrs_records f
			JOIN topic_items ti ON ti.id = f.topic_item_id JOIN topics t ON t.id = ti.topic_id
			WHERE t.collection_id = :collectionId""", nativeQuery = true)
	List<Long> findFsrsLearners(@Param("collectionId") Long collectionId);

	/** Lấy user đã có thẻ được ghi nhận trong hạn mức học ngày của bộ từ. */
	@Query(value = "SELECT user_id FROM study_daily_cards WHERE collection_id = :collectionId", nativeQuery = true)
	List<Long> findDailyCardLearners(@Param("collectionId") Long collectionId);

	/** Lấy user có bản ghi tiến độ ngày của bộ từ, kể cả khi nguồn FSRS không còn cho thấy họ. */
	@Query(value = "SELECT user_id FROM study_daily_progress WHERE collection_id = :collectionId", nativeQuery = true)
	List<Long> findDailyProgressLearners(@Param("collectionId") Long collectionId);

	/** Lấy user đã lưu thiết lập học riêng cho bộ từ để bước xóa nhận diện dữ liệu cần bảo vệ. */
	@Query(value = "SELECT user_id FROM collection_study_settings WHERE collection_id = :collectionId", nativeQuery = true)
	List<Long> findStudySettingsLearners(@Param("collectionId") Long collectionId);

	/**
	 * Nhánh đầu tìm quiz gắn trực tiếp với topic trong bộ. Nhánh sau tìm quiz có câu hỏi lấy từ thẻ của bộ đó.
	 * UNION gộp hai nhóm và bỏ ID trùng.
	 */
	@Query(value = """
			SELECT q.user_id FROM quizzes q JOIN topics t ON t.id = q.topic_id WHERE t.collection_id = :collectionId
			UNION
			SELECT q.user_id FROM quiz_questions qq JOIN quizzes q ON q.id = qq.quiz_id
			JOIN topic_items ti ON ti.id = qq.topic_item_id JOIN topics t ON t.id = ti.topic_id
			WHERE t.collection_id = :collectionId""", nativeQuery = true)
	List<Long> findQuizLearners(@Param("collectionId") Long collectionId);

	/**
	 * Đếm mọi câu hỏi tạo từ thẻ của bộ từ bằng cách nối thẻ và topic.
	 * Không yêu cầu quiz cha còn tồn tại, nên câu hỏi mồ côi vẫn được phát hiện khi kiểm tra xóa.
	 */
	@Query(value = """
			SELECT COUNT(*) FROM quiz_questions qq
			JOIN topic_items ti ON ti.id = qq.topic_item_id JOIN topics t ON t.id = ti.topic_id
			WHERE t.collection_id = :collectionId""", nativeQuery = true)
	long countQuizQuestions(@Param("collectionId") Long collectionId);

	Optional<Collection> findFirstByNameAndOwnerId(String name, Long ownerId);
}

