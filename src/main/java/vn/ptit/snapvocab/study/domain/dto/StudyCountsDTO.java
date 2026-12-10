package vn.ptit.snapvocab.study.domain.dto;

/** Số thẻ có thể học hôm nay, tính cả topic con. Các topic chia sẻ hạn mức còn lại của bộ từ. */
public record StudyCountsDTO(Long collectionId, Long topicId, long newCount, long reviewCount, long learningCount) {
    public long getDueCount() { return reviewCount + learningCount; }
}
