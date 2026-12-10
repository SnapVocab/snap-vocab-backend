package vn.ptit.snapvocab.shop.domain.dto;

/** Nếu nhận ra lần gửi lại, quantity và coinBalance phản ánh trạng thái hiện tại. */
public record PurchaseResultDTO(Long transactionId, Long itemId, int quantity, boolean owned, long coinBalance,
		boolean replayed) {
}
