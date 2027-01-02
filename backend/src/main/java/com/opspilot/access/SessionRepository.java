package com.opspilot.access;

import static com.opspilot.persistence.JdbcValues.instant;
import static com.opspilot.persistence.JdbcValues.text;
import static com.opspilot.persistence.JdbcValues.timestamp;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class SessionRepository {

	private final JdbcTemplate jdbc;

	public SessionRepository(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	public void create(String tokenHash, UUID userId, Instant createdAt, Instant expiresAt) {
		jdbc.update("INSERT INTO user_sessions (token_hash, user_id, created_at, expires_at) VALUES (?, ?, ?, ?)",
			tokenHash, text(userId), timestamp(createdAt), timestamp(expiresAt));
	}

	/** Finds the enabled user of an unexpired session, with the user's current role. */
	public Optional<ActiveSession> findActive(String tokenHash, Instant now) {
		return jdbc.query("""
			SELECT u.*, s.created_at AS session_created_at, s.expires_at AS session_expires_at
			FROM user_sessions s JOIN app_users u ON u.id = s.user_id
			WHERE s.token_hash = ? AND s.expires_at > ? AND u.enabled = 1
			""",
			(row, number) -> new ActiveSession(
				UserRepository.USER.mapRow(row, number),
				instant(row, "session_created_at"),
				instant(row, "session_expires_at")),
			tokenHash, timestamp(now)).stream().findFirst();
	}

	public void delete(String tokenHash) {
		jdbc.update("DELETE FROM user_sessions WHERE token_hash = ?", tokenHash);
	}

	public void deleteAllOf(UUID userId) {
		jdbc.update("DELETE FROM user_sessions WHERE user_id = ?", text(userId));
	}

	public void deleteExpired(Instant now) {
		jdbc.update("DELETE FROM user_sessions WHERE expires_at <= ?", timestamp(now));
	}

	public record ActiveSession(User user, Instant createdAt, Instant expiresAt) {
	}

}
