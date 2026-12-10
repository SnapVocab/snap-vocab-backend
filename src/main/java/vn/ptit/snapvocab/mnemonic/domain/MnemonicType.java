package vn.ptit.snapvocab.mnemonic.domain;

/** Cách AI liên hệ từ tiếng Anh với điều người học tiếng Việt đã biết. */
public enum MnemonicType {
	/** Âm tiếng Anh gợi âm tiếng Việt, ví dụ ambulance liên tưởng đến ăm bu lăng xê. */
	SOUND_ALIKE,
	/** Chơi chữ hoặc tách từ thành những phần quen thuộc. */
	WORDPLAY,
	/** Một tình huống ngắn và dễ hình dung gắn từ với nghĩa. */
	STORY
}
