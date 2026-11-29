package vn.ptit.snapvocab.share.dto;

/** The learner's new copy. */
public record ShareImportResultDTO(Long collectionId, String collectionName, int topicCount, long cardCount) {
}
