package vn.ptit.snapvocab.shop.domain.dto;

/**
 * expectedPrice giúp phát hiện app đang xem giá cũ. Phần trừ coin lấy giá đang bán ở backend.
 * ShopService kiểm tra null để dùng cùng cấu trúc lỗi nghiệp vụ.
 */
public record PurchaseRequest(Long expectedPrice) {
}
