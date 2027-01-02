package com.opspilot.access;

import static com.opspilot.persistence.JdbcValues.enumValue;
import static com.opspilot.persistence.JdbcValues.instant;
import static com.opspilot.persistence.JdbcValues.text;
import static com.opspilot.persistence.JdbcValues.timestamp;
import static com.opspilot.persistence.JdbcValues.uuid;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.opspilot.persistence.ConcurrentUpdateException;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class UserRepository {

	static final RowMapper<User> USER = (row, number) -> new User(
		uuid(row, "id"),
		row.getString("username"),
		row.getString("display_name"),
		row.getString("password_hash"),
		enumValue(row, "role", Role.class),
		row.getInt("enabled") == 1,
		instant(row, "created_at"),
		row.getLong("version"));

	private final JdbcTemplate jdbc;

	public UserRepository(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	/** Inserts a new user or updates one that nobody else changed since it was read. */
	public User save(User user) {
		User stored = user.withVersion(user.version() + 1);
		if (user.version() == User.NOT_STORED) {
			jdbc.update("""
				INSERT INTO app_users (id, username, display_name, password_hash, role, enabled, created_at, version)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?)
				""",
				text(user.id()), user.username(), user.displayName(), user.passwordHash(), text(user.role()),
				user.enabled() ? 1 : 0, timestamp(user.createdAt()), stored.version());
			return stored;
		}
		int updated = jdbc.update("""
			UPDATE app_users SET password_hash = ?, role = ?, enabled = ?, version = ? WHERE id = ? AND version = ?
			""",
			user.passwordHash(), text(user.role()), user.enabled() ? 1 : 0, stored.version(), text(user.id()),
			user.version());
		if (updated == 0) {
			throw new ConcurrentUpdateException("user", user.id());
		}
		return stored;
	}

	public Optional<User> findById(UUID id) {
		return jdbc.query("SELECT * FROM app_users WHERE id = ?", USER, text(id)).stream().findFirst();
	}

	public Optional<User> findByUsername(String username) {
		return jdbc.query("SELECT * FROM app_users WHERE username = ?", USER, username).stream().findFirst();
	}

	public List<User> findAll() {
		return jdbc.query("SELECT * FROM app_users ORDER BY username", USER);
	}

	public boolean hasEnabledAdmin() {
		Integer admins = jdbc.queryForObject(
			"SELECT COUNT(*) FROM app_users WHERE role = 'ADMIN' AND enabled = 1", Integer.class);
		return admins != null && admins > 0;
	}

}
