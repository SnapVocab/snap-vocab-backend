package vn.ptit.snapvocab.share.dto;

/** {@code includeImages}: whether imports also take the cards' image fields. Null keeps the current choice. */
public record ShareSettingsRequest(Boolean includeImages) {
}
