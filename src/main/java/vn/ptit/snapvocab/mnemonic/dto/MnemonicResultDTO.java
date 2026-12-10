package vn.ptit.snapvocab.mnemonic.dto;

/** Mẹo vừa tạo và số lượt tạo còn lại trong ngày của người học. */
public record MnemonicResultDTO(MnemonicDTO mnemonic, int dailyLimit, int remainingToday) {
}
