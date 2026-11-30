package vn.ptit.snapvocab.share.dto;

import java.time.Instant;

/**
 * The owner's view of a collection's sharing. {@code code} is shown as "SV-K7QM-4XPA" and is null while sharing is
 * off. {@code importCount} counts imports of the current code only.
 */
public record ShareStatusDTO(boolean active, String code, boolean includeImages, int importCount, Instant createdAt) {

	public static ShareStatusDTO off() {
		return new ShareStatusDTO(false, null, false, 0, null);
	}
}
