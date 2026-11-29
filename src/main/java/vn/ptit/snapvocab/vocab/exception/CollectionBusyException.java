package vn.ptit.snapvocab.vocab.exception;

/**
 * WI-NF-01: a SYSTEM collection delete found the collection or one of its items locked by another transaction (a
 * learner writing study data, a quiz being created, an admin edit). The delete does not wait, because waiting there
 * can deadlock with a review; nothing was deleted and the admin can retry.
 */
public class CollectionBusyException extends RuntimeException {

	public static final String CODE = "COLLECTION_BUSY";

	public CollectionBusyException() {
		super("The collection is being used right now; nothing was deleted");
	}
}
