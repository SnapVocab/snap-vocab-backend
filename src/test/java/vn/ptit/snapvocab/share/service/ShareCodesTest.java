package vn.ptit.snapvocab.share.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Random;
import org.junit.jupiter.api.Test;

class ShareCodesTest {

	@Test
	void picksTheCodeOutOfAPastedShareMessage() {
		String message = "SV-K7QM-4XPA · bộ từ \"Body and Health\" của Trọng\n"
				+ "Nhập mã trong app SnapVocab để học cùng nhé!";
		assertThat(ShareCodes.extract(message)).contains("K7QM4XPA");
	}

	@Test
	void acceptsTheWaysPeopleTypeACode() {
		assertThat(ShareCodes.extract("SV-K7QM-4XPA")).contains("K7QM4XPA");
		assertThat(ShareCodes.extract("sv k7qm 4xpa")).contains("K7QM4XPA");
		assertThat(ShareCodes.extract("svk7qm4xpa")).contains("K7QM4XPA");
		assertThat(ShareCodes.extract("  k7qm-4xpa ")).contains("K7QM4XPA");
		assertThat(ShareCodes.extract("K7QM4XPA")).contains("K7QM4XPA");
	}

	@Test
	void ignoresWordsThatOnlyLookLikeCodes() {
		// A collection name with a 4-4 pattern is not taken for a code without the SV prefix.
		assertThat(ShareCodes.extract("bộ từ TOEIC-2025 rất hay")).isEmpty();
		// 0, O, 1, I and L are never in a code.
		assertThat(ShareCodes.extract("SV-K7QM-4XP0")).isEmpty();
		assertThat(ShareCodes.extract("SV-LOVE-IELT")).isEmpty();
		assertThat(ShareCodes.extract("")).isEmpty();
		assertThat(ShareCodes.extract(null)).isEmpty();
	}

	@Test
	void skipsAnEarlierSvLookalikeAndKeepsTheRealCode() {
		assertThat(ShareCodes.extract("SVOD-ABCD nhầm, mã thật là SV-K7QM-4XPA")).contains("K7QM4XPA");
	}

	@Test
	void showsCodesWithThePrefixAndADash() {
		assertThat(ShareCodes.display("K7QM4XPA")).isEqualTo("SV-K7QM-4XPA");
	}

	@Test
	void generatesCodesFromTheUnambiguousAlphabetOnly() {
		Random random = new Random(7);
		for (int i = 0; i < 200; i++) {
			String code = ShareCodes.generate(random);
			assertThat(code).hasSize(ShareCodes.LENGTH).matches("[" + ShareCodes.ALPHABET + "]+");
			assertThat(ShareCodes.extract(ShareCodes.display(code))).contains(code);
		}
	}
}
