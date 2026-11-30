package vn.ptit.snapvocab.notification.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record NotificationRevokeRequest(
		@NotBlank @Size(min = 3, max = 500) String reason
) {
	public NotificationRevokeRequest {
		reason = reason == null ? null : reason.strip();
	}
}
