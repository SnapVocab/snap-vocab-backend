package vn.ptit.snapvocab.common.constant;

public final class CacheConstants {

	public static final String USER_COLLECTIONS = "user-collections";
	public static final String TOPIC_TREE = "topic-tree";
	public static final String TOPIC_ITEMS = "topic-items";
	// v2 includes the topic's active template id; v1 entries would silently select the default.
	public static final String TOPIC_SCHEMA = "topic-schema-v2";
	public static final String PRONUNCIATION_HAS_MORE = "pronunciation-has-more";
	public static final String PRONUNCIATION_EXPANSION = "pronunciation-expansion";

	private CacheConstants() {
	}
}

