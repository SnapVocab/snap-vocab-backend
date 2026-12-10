package vn.ptit.snapvocab.mnemonic.service;

/** Từ, nghĩa, định nghĩa và ví dụ đọc từ vai trò trường của template. Trường thiếu có thể rỗng. */
public record WordFacts(String word, String phonetic, String meaning, String definition, String example) {

	public boolean hasWord() {
		return word != null && !word.isBlank();
	}
}
