package vn.ptit.snapvocab.mnemonic.dto;

import java.util.List;

/** total là tổng số từ hay quên. items chứa tối đa limit từ đầu danh sách. */
public record LeechListDTO(List<LeechWordDTO> items, long total, int minForgetCount, int dailyLimit,
		int remainingToday) {
}
