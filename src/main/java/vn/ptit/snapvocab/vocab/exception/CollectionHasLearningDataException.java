package vn.ptit.snapvocab.vocab.exception;

/**
 * WI-NF-01: a SYSTEM collection with learners' study data (SRS cards, daily slots, progress, study settings or
 * quiz history) is not hard-deleted. Soft delete is a separate design (TD-02); there is deliberately no force.
 * {@code learners} can be 0 when the only protected rows have no known owner; the delete is refused anyway.
 */
public class CollectionHasLearningDataException extends RuntimeException {

	public static final String CODE = "COLLECTION_HAS_LEARNING_DATA";

	private final long learners;

	public CollectionHasLearningDataException(long learners) {
		super(learners + " learners have study data in this collection");
		this.learners = learners;
	}

	public long getLearners() {
		return learners;
	}
}
