package vn.ptit.snapvocab.mnemonic.dto;

/** Một từ người học hay quên. mnemonic rỗng khi chưa tạo mẹo nhớ. */
public record LeechWordDTO(Long topicItemId, String word, String meaning, int forgetCount, MnemonicDTO mnemonic) {
}
