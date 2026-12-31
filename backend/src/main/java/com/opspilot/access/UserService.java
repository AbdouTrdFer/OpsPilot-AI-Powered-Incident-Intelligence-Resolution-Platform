package com.opspilot.access;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** User administration. Access is restricted to administrators by {@link SecurityConfiguration}. */
@Service
public class UserService {

	/** BCrypt ignores everything after 72 bytes, so longer passwords would be a false promise. */
	static final int MAX_PASSWORD_BYTES = 72;

	private static final Logger log = LoggerFactory.getLogger(UserService.class);

	private final UserRepository users;
	private final SessionRepository sessions;
	private final PasswordEncoder passwordEncoder;
	private final CurrentActor currentActor;

	public UserService(
			UserRepository users,
			SessionRepository sessions,
			PasswordEncoder passwordEncoder,
			CurrentActor currentActor) {
		this.users = users;
		this.sessions = sessions;
		this.passwordEncoder = passwordEncoder;
		this.currentActor = currentActor;
	}

	@Transactional(readOnly = true)
	public List<User> list() {
		return users.findAll();
	}

	@Transactional
	public User create(String username, String displayName, String password, Role role) {
		String normalized = SessionService.normalizeUsername(username);
		if (CurrentActor.RESERVED.contains(normalized)) {
			throw new InvalidUserException("The username '" + normalized + "' is reserved");
		}
		User user = new User(UUID.randomUUID(), normalized,
			displayName == null || displayName.isBlank() ? normalized : displayName.trim(),
			encode(password), role, true, Instant.now(), User.NOT_STORED);
		try {
			User stored = users.save(user);
			log.info("{} created {}", currentActor.name(), stored);
			return stored;
		}
		catch (DuplicateKeyException exception) {
			throw new UserConflictException("The username '" + normalized + "' is already taken");
		}
	}

	/**
	 * Changes the given properties; null leaves a property as it is. A new password or a disabled
	 * account ends all sessions of that user.
	 */
	@Transactional
	public User update(UUID id, Role role, Boolean enabled, String password) {
		User user = users.findById(id).orElseThrow(() -> new UserNotFoundException(id));
		Role newRole = role == null ? user.role() : role;
		boolean newEnabled = enabled == null ? user.enabled() : enabled;
		if (user.username().equals(currentActor.name()) && (newRole != user.role() || !newEnabled)) {
			// Prevents locking yourself out. If two administrators still manage to demote each other at
			// the same moment, ensureAdministrator restores access at the next start.
			throw new UserConflictException("You cannot change your own role or disable your own account");
		}
		User stored = users.save(user.with(newRole, newEnabled, password == null ? user.passwordHash() : encode(password)));
		if (password != null || !newEnabled) {
			sessions.deleteAllOf(id);
		}
		log.info("{} updated {}{}", currentActor.name(), stored, password == null ? "" : " (new password)");
		return stored;
	}

	/**
	 * Makes sure somebody can administer OpsPilot. Does nothing while an enabled administrator exists;
	 * otherwise creates the configured account, or restores it if it was disabled or demoted.
	 */
	@Transactional
	public void ensureAdministrator(String username, String password) {
		if (users.hasEnabledAdmin()) {
			return;
		}
		if (password == null || password.isBlank()) {
			log.warn("No administrator exists, so nobody can sign in. Set OPSPILOT_ADMIN_PASSWORD and restart.");
			return;
		}
		String normalized = SessionService.normalizeUsername(username);
		User existing = users.findByUsername(normalized).orElse(null);
		if (existing == null) {
			create(normalized, "Administrator", password, Role.ADMIN);
		}
		else {
			users.save(existing.with(Role.ADMIN, true, encode(password)));
			sessions.deleteAllOf(existing.id());
			log.warn("Restored administrator '{}' because no enabled administrator was left", normalized);
		}
	}

	private String encode(String password) {
		if (password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
			throw new InvalidUserException("password must be at most " + MAX_PASSWORD_BYTES + " bytes in UTF-8");
		}
		return passwordEncoder.encode(password);
	}

}
