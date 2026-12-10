package vn.ptit.snapvocab.shop.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import vn.ptit.snapvocab.shop.domain.ShopItem;
import vn.ptit.snapvocab.shop.domain.enumeration.ShopItemStatus;
import vn.ptit.snapvocab.shop.domain.enumeration.ShopItemType;

/** Đọc danh mục cửa hàng và kiểm tra ràng buộc mã, loại và trạng thái vật phẩm. */
@Repository
public interface ShopItemRepository extends JpaRepository<ShopItem, Long> {

	/** Tra một vật phẩm theo mã ổn định, kể cả vật phẩm từng được lưu trữ. */
	Optional<ShopItem> findByCode(String code);

	/** Tra theo lô các mã vật phẩm để ghép danh mục hoặc phần thưởng. */
	List<ShopItem> findByCodeIn(java.util.Collection<String> codes);

	/**
	 * Lấy vật phẩm đã công bố, cho phép mua và đang trong khung giờ bán.
	 * Nếu availableUntil là 10:00 thì lúc đúng 10:00 món đó đã hết bán.
	 * type rỗng lấy mọi loại. Kết quả sắp theo sortOrder rồi ID để giữ thứ tự ổn định.
	 */
	@Query("SELECT i FROM ShopItem i "
			+ "WHERE i.status = vn.ptit.snapvocab.shop.domain.enumeration.ShopItemStatus.PUBLISHED "
			+ "AND i.purchasable = true "
			+ "AND (i.availableFrom IS NULL OR i.availableFrom <= :now) "
			+ "AND (i.availableUntil IS NULL OR i.availableUntil > :now) "
			+ "AND (:type IS NULL OR i.type = :type) "
			+ "ORDER BY i.sortOrder, i.id")
	List<ShopItem> findCatalog(@Param("now") Instant now, @Param("type") ShopItemType type);

	/**
	 * Tìm vật phẩm trong trang admin theo trạng thái, loại và mã hoặc tên.
	 * Ví dụ q bằng {@code %khung%} sẽ khớp cả mã lẫn tên có chữ khung.
	 */
	@Query("SELECT i FROM ShopItem i "
			+ "WHERE (:status IS NULL OR i.status = :status) "
			+ "AND (:type IS NULL OR i.type = :type) "
			+ "AND (:q IS NULL OR LOWER(i.code) LIKE :q OR LOWER(i.name) LIKE :q)")
	Page<ShopItem> search(@Param("status") ShopItemStatus status, @Param("type") ShopItemType type,
			@Param("q") String q, Pageable pageable);

	/** Kiểm tra mã đã thuộc một vật phẩm khác trước khi cập nhật. */
	boolean existsByCodeAndIdNot(String code, Long id);

	/** Kiểm tra có vật phẩm khác cùng loại và trạng thái, ví dụ để chặn mở bán hai món giữ streak. */
	boolean existsByTypeAndStatusAndIdNot(ShopItemType type, ShopItemStatus status, Long id);
}
