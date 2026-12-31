package com.opspilot.access;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * An account that can sign in.
 *
 * @param username unique, lower case
 * @param version stored revision, used to detect concurrent changes; {@link #NOT_STORED} if unsaved
 */
public record User(
		UUID id,
		String username,
		String displayName,
		String passwordHash,
		Role role,
		boolean enabled,
		Instant createdAt,
		long version) {

	public static final long NOT_STORED = 0;

	public User {
		Objects.requireNonNull(id, "id must not be null");
		Objects.requireNonNull(username, "username must not be null");
		Objects.requireNonNull(displayName, "displayName must not be null");
		Objects.requireNonNull(passwordHash, "passwordHash must not be null");
		Objects.requireNonNull(role, "role must not be null");
		Objects.requireNonNull(createdAt, "createdAt must not be null");
	}

	User with(Role newRole, boolean newEnabled, String newPasswordHash) {
		return new User(id, username, displayName, newPasswordHash, newRole, newEnabled, createdAt, version);
	}

	User withVersion(long newVersion) {
		return new User(id, username, displayName, passwordHash, role, enabled, createdAt, newVersion);
	}

	/** Never print the password hash, for example through a log statement. */
	@Override
	public String toString() {
		return "User[" + username + ", " + role + (enabled ? "" : ", disabled") + "]";
	}

}
