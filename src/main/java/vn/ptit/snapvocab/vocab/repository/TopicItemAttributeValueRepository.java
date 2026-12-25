package vn.ptit.snapvocab.vocab.repository;


import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import vn.ptit.snapvocab.vocab.domain.TopicItemAttributeValue;
import vn.ptit.snapvocab.vocab.domain.dto.topic.TopicItemValueRow;

@Repository
public interface TopicItemAttributeValueRepository extends JpaRepository<TopicItemAttributeValue, Long> {

	/** Verify old clients' joined text against a single dictionary entry before splitting it. */
	@Query(value = """
			SELECT w.id, COALESCE(tr.translation,d.definition)
			FROM words w
			LEFT JOIN translations tr ON tr.word_id=w.id AND tr.lang_code='vi' AND TRIM(tr.translation)<>''
			LEFT JOIN word_definitions wd ON wd.word_id=w.id AND tr.id IS NULL
			LEFT JOIN definitions d ON d.id=wd.definition_id AND d.definition_lang='vi'
			WHERE w.word=:word AND w.lang_code='en' AND w.deleted_at IS NULL AND (tr.id IS NOT NULL OR d.id IS NOT NULL)
			""", nativeQuery = true)
	List<Object[]> findTranslationCandidates(@Param("word") String word);

	long countByAttributeId(Long attributeId);

	@Query("""
			SELECT CASE WHEN COUNT(v) > 0 THEN true ELSE false END
			FROM TopicItemAttributeValue v
			JOIN v.groupInstance gi JOIN gi.item i JOIN i.topic t JOIN t.collection c
			WHERE t.hiddenAt IS NULL AND (c.type = SYSTEM OR c.owner.id = :userId)
			  AND v.attribute.dataType IN (IMAGE, AUDIO) AND v.value = :key
			""")
	boolean canReadCardMedia(@Param("userId") Long userId, @Param("key") String key);

	/**
	 * Tra các topic cá nhân có trường TARGET_WORD khớp một từ trong danh sách.
	 * Trả chữ thường của từ cùng ID và tên topic, collection để app gắn vào danh sách từ đã lưu.
	 */
	@Query("""
			SELECT DISTINCT LOWER(TRIM(v.value)), t.id, t.name, c.id, c.name
			FROM TopicItemAttributeValue v
			JOIN v.groupInstance gi
			JOIN gi.item ti
			JOIN ti.topic t
			JOIN t.collection c
			JOIN TemplateField f ON f.schemaAttribute.id = v.attribute.id
			JOIN f.element e
			WHERE c.owner.id = :userId AND c.type = :userType
			  AND e.template.id = t.activeTemplate.id AND f.semanticRole = :role
			  AND LOWER(TRIM(v.value)) IN :words
			""")
	List<Object[]> findOwnTopicsContaining(@Param("userId") Long userId,
			@Param("userType") vn.ptit.snapvocab.vocab.domain.enumeration.CollectionType userType,
			@Param("role") vn.ptit.snapvocab.vocab.domain.enumeration.SemanticRole role,
			@Param("words") Collection<String> words);

	/** Lấy giá trị mang role được chọn trong các bộ từ thuộc loại yêu cầu. */
	@Query("""
			SELECT DISTINCT TRIM(v.value)
			FROM TopicItemAttributeValue v
			JOIN v.groupInstance gi
			JOIN gi.item ti
			JOIN ti.topic t
			JOIN t.collection c
			JOIN TemplateField f ON f.schemaAttribute.id = v.attribute.id
			JOIN f.element e
			WHERE c.type = :type AND e.template.id = t.activeTemplate.id AND f.semanticRole = :role
			""")
	List<String> findValuesByCollectionTypeAndRole(
			@Param("type") vn.ptit.snapvocab.vocab.domain.enumeration.CollectionType type,
			@Param("role") vn.ptit.snapvocab.vocab.domain.enumeration.SemanticRole role);

	@Query("""
			SELECT new vn.ptit.snapvocab.vocab.domain.dto.topic.TopicItemValueRow(
			    ti.id, v.attribute.id, v.value)
			FROM TopicItemAttributeValue v
			JOIN v.groupInstance gi
			JOIN gi.item ti
			WHERE ti.topic.id IN :topicIds AND v.attribute.id IN :attributeIds
			ORDER BY ti.id, gi.position, v.id
			""")
	List<TopicItemValueRow> findItemValues(@Param("topicIds") Collection<Long> topicIds,
			@Param("attributeIds") Collection<Long> attributeIds);

	@Query("""
			SELECT new vn.ptit.snapvocab.vocab.domain.dto.topic.TopicItemValueRow(
			    ti.id, v.attribute.id, v.value)
			FROM TopicItemAttributeValue v
			JOIN v.groupInstance gi
			JOIN gi.item ti
			WHERE ti.id = :itemId AND v.attribute.id IN :attributeIds
			ORDER BY gi.position, v.id
			""")
	List<TopicItemValueRow> findValuesOfItem(@Param("itemId") Long itemId,
			@Param("attributeIds") Collection<Long> attributeIds);

	@Query("""
			SELECT ti.id, sa.id, sa.name, v.value
			FROM TopicItemAttributeValue v
			JOIN v.groupInstance gi
			JOIN gi.item ti
			JOIN v.attribute sa
			WHERE ti.topic.id IN :topicIds
			ORDER BY ti.id, gi.position, sa.position, v.id
			""")
	List<Object[]> findFlatValuesByTopicIds(@Param("topicIds") Collection<Long> topicIds);

	/**
	 * Đọc theo lô item, role và giá trị qua template đang dùng của từng topic.
	 * Giữ thứ tự nhóm lặp để service lấy được nghĩa hoặc ví dụ đầu tiên.
	 */
	@Query("""
			SELECT ti.id, f.semanticRole, v.value
			FROM TopicItemAttributeValue v
			JOIN v.groupInstance gi
			JOIN gi.item ti
			JOIN ti.topic t
			JOIN TemplateField f ON f.schemaAttribute.id = v.attribute.id
			JOIN f.element e
			WHERE ti.id IN :itemIds AND e.template.id = t.activeTemplate.id AND f.semanticRole IN :roles
			ORDER BY ti.id, gi.position, v.id
			""")
	List<Object[]> findRoleValuesOfItems(@Param("itemIds") Collection<Long> itemIds,
			@Param("roles") Collection<vn.ptit.snapvocab.vocab.domain.enumeration.SemanticRole> roles);

	/** Đọc item, tên trường và giá trị làm phương án dự phòng khi template thiếu binding. */
	@Query("""
			SELECT ti.id, sa.name, v.value
			FROM TopicItemAttributeValue v
			JOIN v.groupInstance gi
			JOIN gi.item ti
			JOIN v.attribute sa
			WHERE ti.id IN :itemIds
			ORDER BY ti.id, gi.position, sa.position, v.id
			""")
	List<Object[]> findFlatValuesByItemIds(@Param("itemIds") Collection<Long> itemIds);
}
