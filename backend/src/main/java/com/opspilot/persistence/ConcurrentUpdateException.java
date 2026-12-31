package com.opspilot.persistence;

/**
 * Someone else changed the record between reading and saving it.
 *
 * <p>Nothing was written. The caller should reload the record and decide again instead of silently
 * overwriting the other change.
 */
public class ConcurrentUpdateException extends RuntimeException {

	private final String resource;
	private final Object id;

	public ConcurrentUpdateException(String resource, Object id) {
		super(resource + " " + id + " was changed concurrently");
		this.resource = resource;
		this.id = id;
	}

	/** Human-readable kind of record, for example {@code incident}. */
	public String getResource() {
		return resource;
	}

	public Object getId() {
		return id;
	}

}
