package vn.ptit.snapvocab.vocab.repository;

import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import vn.ptit.snapvocab.vocab.domain.TopicItem;
import vn.ptit.snapvocab.vocab.domain.dto.topic.TopicItemAttributeRow;

@Repository
public interface TopicItemRepository extends JpaRepository<TopicItem, Long> {

	Optional<TopicItem> findByIdAndTopicId(Long id, Long topicId);

	@Query("""
			SELECT ti
			FROM TopicItem ti
			WHERE ti.id IN :ids
			""")
	List<TopicItem> findItemsByIds(@Param("ids") List<Long> ids);

	/**
	 * Lấy trang ID thẻ trước khi đọc các giá trị EAV để phân trang theo thẻ thay vì theo dòng giá trị.
	 * Truyền topicId để lọc topic và pageable để chọn trang, kích thước và cách sắp.
	 */
	@Query("""
			SELECT ti.id
			FROM TopicItem ti
			WHERE ti.topic.id = :topicId
			ORDER BY ti.id
			""")
	Page<Long> findIdsByTopicId(
			@Param("topicId") Long topicId,
			Pageable pageable
	);

	interface CollectionWordCount {
		Long getCollectionId();

		Long getTotal();
	}

	interface TopicWordCount {
		Long getTopicId();

		Long getTotal();
	}

	@Query("""
			SELECT ti.topic.id AS topicId, COUNT(ti) AS total FROM TopicItem ti
			WHERE ti.topic.id IN :topicIds
			GROUP BY ti.topic.id
			""")
	List<TopicWordCount> countByTopicIds(@Param("topicIds") List<Long> topicIds);

	@Query("""
			SELECT ti.topic.collection.id AS collectionId, COUNT(ti) AS total FROM TopicItem ti
			WHERE ti.topic.collection.id IN :collectionIds
			GROUP BY ti.topic.collection.id
			""")
	List<CollectionWordCount> countByCollectionIds(@Param("collectionIds") List<Long> collectionIds);

	long countByTopicIdIn(List<Long> topicIds);

	@Query("SELECT COUNT(ti) FROM TopicItem ti WHERE ti.topic.collection.owner.id = :userId")
	long countOwnedBy(@Param("userId") Long userId);

	default boolean existsOwnedBy(Long userId) {
		return countOwnedBy(userId) > 0;
	}

	/**
	 * Đếm thẻ trong thư viện học, gồm bộ riêng và bộ hệ thống đã bắt đầu học hoặc cấu hình.
	 * Đây là mẫu số của tiến độ đã học.
	 */
	@Query("""
			SELECT COUNT(ti) FROM TopicItem ti JOIN ti.topic t JOIN t.collection c
			WHERE c.owner.id = :userId
			   OR (c.type = vn.ptit.snapvocab.vocab.domain.enumeration.CollectionType.SYSTEM
			       AND (EXISTS (SELECT 1 FROM FsrsRecord fr WHERE fr.user.id = :userId AND fr.topicItem.topic.collection = c)
			            OR EXISTS (SELECT 1 FROM CollectionStudySettings s WHERE s.user.id = :userId AND s.collection = c)))
			""")
	long countLibraryWords(@Param("userId") Long userId);

	@Query("""
			SELECT DISTINCT ti
			FROM TopicItem ti
			LEFT JOIN FETCH ti.groupInstances gi
			WHERE ti.topic.id = :topicId
			""")
	List<TopicItem> findByTopicIdWithEav(@Param("topicId") Long topicId);
	/** Trả ID thẻ và ID topic của các topic được truyền, cũ nhất trước. */
	@Query("SELECT ti.id, ti.topic.id FROM TopicItem ti WHERE ti.topic.id IN :topicIds ORDER BY ti.id")
	List<Object[]> findIdsAndTopicIds(@Param("topicIds") java.util.Collection<Long> topicIds);

	/**
	 * Tải theo lô các dòng EAV cho danh sách ID thẻ. Nối nhóm, trường và giá trị để service dựng lại JSON.
	 * Giữ thứ tự nhóm, lượt lặp và vị trí trường.
	 */
	@Query("""
			SELECT new vn.ptit.snapvocab.vocab.domain.dto.topic.TopicItemAttributeRow(
			    ti.id,
			    ti.createdAt,
			    sag.id,
			    sag.name,
			    sag.label,
			    sag.multiple,
			    tiag.id,
			    tiag.position,
			    sa.id,
			    sa.name,
			    sa.label,
			    sa.dataType,
			    sa.required,
			    sa.position,
			    tiav.value
			)
			FROM TopicItem ti
			JOIN ti.groupInstances tiag
			JOIN tiag.groupDefinition sag
			JOIN tiag.values tiav
			JOIN tiav.attribute sa
			WHERE ti.id IN :topicItemIds
			ORDER BY
			    sag.position,
			    tiag.position,
			    sa.position
			""")
	List<TopicItemAttributeRow> findAttributeRows(
			@Param("topicItemIds") List<Long> topicItemIds
	);


	/**
	 * Lấy tối đa limit ID mới nhất của topic khi chưa có cursor.
	 */
	@Query("""
			SELECT ti.id
			FROM TopicItem ti
			WHERE ti.topic.id = :topicId
			ORDER BY ti.id DESC
			LIMIT :limit
			""")
	List<Long> findTopIdsByTopicId(
			@Param("topicId") Long topicId,
			@Param("limit") Long limit
	);

	/**
	 * Đọc tối đa limit ID nhỏ hơn cursor trong topic. Ví dụ trang trước kết thúc ở ID 42 thì trang sau có thể bắt đầu ở 41.
	 */
	@Query("""
			SELECT ti.id
			FROM TopicItem ti
			WHERE ti.topic.id = :topicId AND ti.id < :cursor
			ORDER BY ti.id DESC
			LIMIT :limit
			""")
	List<Long> findIdsByTopicIdAndCursor(
			@Param("topicId") Long topicId,
			@Param("cursor") Long cursor,
			@Param("limit") Long limit
	);

	// Lịch FSRS và thẻ học ngày lấy khóa đọc trên thẻ qua kiểm tra FK. Tạo quiz khóa đọc trực tiếp vì câu hỏi không có FK tới thẻ.
	// Luồng xóa giữ khóa ghi và đọc lại dữ liệu học dưới READ_COMMITTED.

	/**
	 * Khóa ghi thẻ trước khi kiểm tra dữ liệu học và xóa.
	 * Ghi lịch FSRS hoặc thẻ theo ngày cần khóa đọc qua khóa ngoại. Tạo quiz lấy khóa đọc tường minh vì câu hỏi không có FK tới thẻ.
	 * Luồng xóa kiểm tra lịch sử sau khi lấy khóa, nên thấy dữ liệu của các lượt vừa commit.
	 */
	@Query(value = "SELECT id FROM topic_items WHERE id = :itemId FOR UPDATE", nativeQuery = true)
	List<Long> lockForDelete(@Param("itemId") Long itemId);

	/** Khóa ghi toàn bộ thẻ của topic trước khi kiểm tra dữ liệu học hoặc xóa hàng loạt. */
	@Query(value = "SELECT id FROM topic_items WHERE topic_id = :topicId FOR UPDATE", nativeQuery = true)
	List<Long> lockTopicItemsForDelete(@Param("topicId") Long topicId);

	/**
	 * Khóa đọc các thẻ được dùng để tạo quiz, ngăn lượt xóa chạy cùng lúc.
	 * LOCK IN SHARE MODE tương thích MariaDB. FORCE INDEX PRIMARY buộc khóa trên bản ghi chính thay vì chỉ trên index phụ.
	 */
	@Query(value = "SELECT id FROM topic_items FORCE INDEX (PRIMARY) WHERE id IN (:ids) LOCK IN SHARE MODE", nativeQuery = true)
	List<Long> lockForQuiz(@Param("ids") java.util.Collection<Long> ids);

	/** Gộp user có lịch FSRS, thẻ học theo ngày hoặc câu hỏi quiz từ thẻ này. UNION loại ID trùng giữa các nguồn. */
	@Query(value = """
			SELECT user_id FROM fsrs_records WHERE topic_item_id = :itemId
			UNION SELECT user_id FROM study_daily_cards WHERE topic_item_id = :itemId
			UNION SELECT q.user_id FROM quiz_questions qq JOIN quizzes q ON q.id = qq.quiz_id WHERE qq.topic_item_id = :itemId
			""", nativeQuery = true)
	List<Long> findItemLearners(@Param("itemId") Long itemId);

	/**
	 * Gộp user có lịch ôn, thẻ theo ngày hoặc câu hỏi lấy từ các thẻ của topic.
	 * Tính thêm người đã tạo quiz hoặc truyện AI gắn trực tiếp với topic. Dùng UNION để mỗi user chỉ xuất hiện một lần.
	 */
	@Query(value = """
			SELECT f.user_id FROM fsrs_records f JOIN topic_items ti ON ti.id = f.topic_item_id WHERE ti.topic_id = :topicId
			UNION SELECT d.user_id FROM study_daily_cards d JOIN topic_items ti ON ti.id = d.topic_item_id
				WHERE ti.topic_id = :topicId
			UNION SELECT q.user_id FROM quiz_questions qq JOIN quizzes q ON q.id = qq.quiz_id
				JOIN topic_items ti ON ti.id = qq.topic_item_id WHERE ti.topic_id = :topicId
			UNION SELECT q.user_id FROM quizzes q WHERE q.topic_id = :topicId
			UNION SELECT s.user_id FROM ai_stories s WHERE s.topic_id = :topicId
			""", nativeQuery = true)
	List<Long> findTopicLearners(@Param("topicId") Long topicId);

	/** Xóa các giá trị EAV bằng cách nối qua nhóm và thẻ của topic. Đây là bước đầu của xóa thẻ hàng loạt, trước bước xóa nhóm. */
	@Modifying
	@Query(value = """
			DELETE v FROM topic_item_attribute_values v
			JOIN topic_item_attribute_groups g ON g.id = v.group_instance_id
			JOIN topic_items ti ON ti.id = g.topic_item_id
			WHERE ti.topic_id = :topicId
			""", nativeQuery = true)
	int deleteValuesOfTopic(@Param("topicId") Long topicId);

	/** Xóa các nhóm EAV của thẻ thuộc topic sau khi giá trị bên trong đã được xóa. */
	@Modifying
	@Query(value = """
			DELETE g FROM topic_item_attribute_groups g
			JOIN topic_items ti ON ti.id = g.topic_item_id
			WHERE ti.topic_id = :topicId
			""", nativeQuery = true)
	int deleteGroupsOfTopic(@Param("topicId") Long topicId);

	/** Xóa các dòng thẻ sau khi đã xóa giá trị và nhóm EAV phụ thuộc. */
	@Modifying
	@Query(value = "DELETE FROM topic_items WHERE topic_id = :topicId", nativeQuery = true)
	int deleteItemsOfTopic(@Param("topicId") Long topicId);
}
