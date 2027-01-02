package com.opspilot.access;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** User administration, for administrators only. */
@RestController
@RequestMapping("/api/v1/users")
public class UserController {

	private final UserService users;

	public UserController(UserService users) {
		this.users = users;
	}

	@GetMapping
	public List<UserResponse> list() {
		return users.list().stream().map(UserResponse::from).toList();
	}

	@PostMapping
	public ResponseEntity<UserResponse> create(@Valid @RequestBody CreateUserRequest request) {
		UserResponse response = UserResponse.from(
			users.create(request.username(), request.displayName(), request.password(), request.role()));
		return ResponseEntity.created(URI.create("/api/v1/users/" + response.id())).body(response);
	}

	/** Changes only the properties that are present in the body. */
	@PatchMapping("/{id}")
	public UserResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateUserRequest request) {
		return UserResponse.from(users.update(id, request.role(), request.enabled(), request.password()));
	}

	public record CreateUserRequest(
			@NotBlank(message = "username is required")
			@Pattern(regexp = "[A-Za-z0-9._-]{3,50}",
				message = "username must be 3 to 50 letters, digits, dots, dashes or underscores")
			String username,

			@Size(max = 100, message = "displayName must be at most 100 characters")
			String displayName,

			@NotNull(message = "password is required")
			@Size(min = 12, max = 72, message = "password must be 12 to 72 characters")
			String password,

			@NotNull(message = "role is required")
			Role role) {

		@Override
		public String toString() {
			return "CreateUserRequest[" + username + ", " + role + "]";
		}

	}

	public record UpdateUserRequest(
			Role role,
			Boolean enabled,
			@Size(min = 12, max = 72, message = "password must be 12 to 72 characters")
			String password) {

		@Override
		public String toString() {
			return "UpdateUserRequest[" + role + ", " + enabled + "]";
		}

	}

}
