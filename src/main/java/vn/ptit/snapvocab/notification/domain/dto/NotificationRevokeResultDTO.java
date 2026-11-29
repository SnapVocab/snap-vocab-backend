package vn.ptit.snapvocab.notification.domain.dto;

import java.time.Instant;

public record NotificationRevokeResultDTO(
		Long id,
		String status,
		Instant revokedAt,
		String revokedBy,
		String recallReason,
		int removedInboxCount
) {}
