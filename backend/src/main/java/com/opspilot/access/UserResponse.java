package com.opspilot.access;

import java.time.Instant;
import java.util.UUID;

public record UserResponse(UUID id, String username, String displayName, Role role, boolean enabled, Instant createdAt) {

	public static UserResponse from(User user) {
		return new UserResponse(user.id(), user.username(), user.displayName(), user.role(), user.enabled(),
			user.createdAt());
	}

}
