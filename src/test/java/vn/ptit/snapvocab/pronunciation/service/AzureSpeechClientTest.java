package vn.ptit.snapvocab.pronunciation.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class AzureSpeechClientTest {
	private final AzureSpeechClient client = new AzureSpeechClient(null, new ObjectMapper(), null);

	@Test
	void readsNestedAndFlatScoresWithoutTreatingMissingPhonesAsZero() {
		var result = client.parseAzureResponse("""
				{"RecognitionStatus":"Success","Duration":14000000,"NBest":[{
				  "PronunciationAssessment":{"ProsodyScore":81},"Words":[{"Word":"pop",
				  "Syllables":[{"Syllable":"pɑp","AccuracyScore":77}],
				  "Phonemes":[{"Phoneme":"p","AccuracyScore":0,"Duration":720000,"Offset":1000000},
				              {"Phoneme":"ɑ","PronunciationAssessment":{"AccuracyScore":83.6,
				                "NBestPhonemes":[{"Phoneme":"ɔ","Score":87}]}},
				              {"Phoneme":"p","AccuracyScore":98},{"Phoneme":"x"}]}]}]}
				""", "pop");
		assertThat(result.prosodyScore()).isEqualTo(81);
		assertThat(result.durationMs()).isEqualTo(1400);
		assertThat(result.phonemes()).extracting("accuracyScore").containsExactly(0, 84, 98);
		assertThat(result.phonemes().get(0).offsetMs()).isEqualTo(100);
		assertThat(result.phonemes().get(0).durationMs()).isEqualTo(72);
		assertThat(result.phonemes().get(1).candidates().get(0).phoneme()).isEqualTo("ɔ");
		assertThat(result.words().get(0).syllables().get(0).accuracyScore()).isEqualTo(77);
	}

	@Test
	void noRecognitionHasNoScoresForIndividualSounds() {
		var result = client.parseAzureResponse("{\"RecognitionStatus\":\"NoMatch\"}", "pop");
		assertThat(result.phonemes()).isEmpty();
		assertThat(result.prosodyScore()).isNull();
	}
}
