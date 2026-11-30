package vn.ptit.snapvocab.notification.domain.dto;

public record AdminNotificationSummaryDTO(
		long totalSent,
		long activeCount,
		long revokedCount,
		long totalRecipients,
		long totalRead,
		double readRate
) {}
