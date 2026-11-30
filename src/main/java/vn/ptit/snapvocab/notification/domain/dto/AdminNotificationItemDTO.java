package vn.ptit.snapvocab.notification.domain.dto;

import java.time.Instant;
import vn.ptit.snapvocab.notification.domain.enumeration.NotificationType;

public record AdminNotificationItemDTO(
		Long id,
		String title,
		String content,
		NotificationType type,
		String route,
		String dedupeKey,
		Instant createdAt,
		Instant revokedAt,
		String revokedBy,
		String recallReason,
		String status,
		long recipientCount,
		long readCount,
		long unreadCount
) {}
