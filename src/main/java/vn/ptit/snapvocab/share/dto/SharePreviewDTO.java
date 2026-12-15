package vn.ptit.snapvocab.share.dto;

/**
 * Nội dung xem trước mã. Chỉ trả tên của chủ bộ từ.
 * importedCollectionId trả ID bản sao còn tồn tại của người đang xem nếu có.
 */
public record SharePreviewDTO(String code, String collectionName, String ownerName, int topicCount, long cardCount,
		boolean includeImages, boolean ownCollection, Long importedCollectionId) {
}
