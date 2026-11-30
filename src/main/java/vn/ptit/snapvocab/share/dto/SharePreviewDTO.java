package vn.ptit.snapvocab.share.dto;

/**
 * What a code shares, before importing. {@code ownerName} is the owner's first name only, never the email.
 * {@code importedCollectionId} is the learner's existing copy, if they still have one.
 */
public record SharePreviewDTO(String code, String collectionName, String ownerName, int topicCount, long cardCount,
		boolean includeImages, boolean ownCollection, Long importedCollectionId) {
}
