package vn.ptit.snapvocab.share.dto;

/** Thông tin bản sao vừa nhập vào thư viện của người học. */
public record ShareImportResultDTO(Long collectionId, String collectionName, int topicCount, long cardCount) {
}
