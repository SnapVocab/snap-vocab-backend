package vn.ptit.snapvocab.notification.domain.dto;

import java.util.List;

public record AdminNotificationPageDTO(
		List<AdminNotificationItemDTO> items,
		long totalElements,
		int totalPages,
		int currentPage,
		int pageSize,
		AdminNotificationSummaryDTO summary
) {}
