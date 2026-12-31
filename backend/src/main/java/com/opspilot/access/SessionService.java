package com.opspilot.access;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;

import com.opspilot.access.SessionRepository.ActiveSession;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Signs users in and out. A session is a random token held by the client; the database only knows
 * its hash. Every request looks the session up, so signing out, disabling a user or changing a role
 * takes effect immediately on every backend replica.
 */
@Service
public class SessionService {

	private static final int TOKEN_BYTES = 32;

	private final SecureRandom random = new SecureRandom();
	private final UserRepository users;
	private final SessionRepository sessions;
	private final PasswordEncoder passwordEncoder;
	private final Duration timeToLive;
	private final String unknownUserHash;

	public SessionService(
			UserRepository users,
			SessionRepository sessions,
			PasswordEncoder passwordEncoder,
			@Value("${opspilot.auth.session-ttl:12h}") Duration timeToLive) {
		this.users = users;
		this.sessions = sessions;
		this.passwordEncoder = passwordEncoder;
		this.timeToLive = timeToLive;
		this.unknownUserHash = passwordEncoder.encode(newToken());
	}

	/** Checks the credentials and opens a session. Every kind of failure looks the same to the caller. */
	@Transactional
	public NewSession signIn(String username, String password) {
		User user = users.findByUsername(normalizeUsername(username)).orElse(null);
		// Always verify a hash, so response times do not reveal which usernames exist.
		boolean passwordMatches = passwordEncoder.matches(password, user == null ? unknownUserHash : user.passwordHash());
		if (user == null || !passwordMatches || !user.enabled()) {
			throw new BadCredentialsException("Invalid username or password");
		}
		Instant now = Instant.now();
		sessions.deleteExpired(now);
		String token = newToken();
		Instant expiresAt = now.plus(timeToLive);
		sessions.create(hash(token), user.id(), now, expiresAt);
		return new NewSession(token, expiresAt, user);
	}

	@Transactional(readOnly = true)
	public Optional<ActiveSession> findActive(String token) {
		return sessions.findActive(hash(token), Instant.now());
	}

	@Transactional
	public void signOut(String token) {
		sessions.delete(hash(token));
	}

	static String normalizeUsername(String username) {
		return username.trim().toLowerCase(Locale.ROOT);
	}

	private String newToken() {
		byte[] bytes = new byte[TOKEN_BYTES];
		random.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}

	/** The token already has 256 bits of entropy, so a fast unsalted hash is sufficient here. */
	static String hash(String token) {
		try {
			return HexFormat.of().formatHex(
				MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
		}
		catch (NoSuchAlgorithmException exception) {
			throw new IllegalStateException("SHA-256 is required by every Java platform", exception);
		}
	}

	public record NewSession(String token, Instant expiresAt, User user) {

		@Override
		public String toString() {
			return "NewSession[" + user + "]";
		}

	}

}
