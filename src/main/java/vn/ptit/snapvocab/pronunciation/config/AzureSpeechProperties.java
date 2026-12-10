package vn.ptit.snapvocab.pronunciation.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "azure.speech")
@Getter
@Setter
public class AzureSpeechProperties {

	private String key = "";
	private String region = "eastasia";
	private String endpoint = "https://eastasia.stt.speech.microsoft.com/speech/recognition/conversation/cognitiveservices/v1";
	private String language = "en-US";
	private String format = "detailed";
	private String contentType = "audio/wav; codecs=audio/pcm; samplerate=16000";
	/** Quota ngày bằng 0 là không giới hạn số lượt. File vẫn chịu giới hạn dung lượng và thời lượng. */
	private int quotaPerDay = 0;
	private int maxAudioMb = 5;
	private int maxAudioSeconds = 15;
	private int timeoutMs = 15000;
}

