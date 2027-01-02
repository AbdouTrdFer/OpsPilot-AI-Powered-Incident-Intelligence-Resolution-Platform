package com.opspilot.access;

import java.time.Instant;

import com.opspilot.access.SessionService.NewSession;

import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.OAuth2AuthenticatedPrincipal;
import org.springframework.security.oauth2.server.resource.authentication.BearerTokenAuthentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

	private final SessionService sessions;

	public AuthController(SessionService sessions) {
		this.sessions = sessions;
	}

	/** Exchanges a username and password for a session token. */
	@SecurityRequirements
	@PostMapping("/login")
	public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
		NewSession session = sessions.signIn(request.username(), request.password());
		return ResponseEntity.ok()
			.cacheControl(CacheControl.noStore())
			.body(new LoginResponse(session.token(), session.expiresAt(), UserResponse.from(session.user())));
	}

	/** Describes the signed-in user, so clients can adapt to the role. */
	@GetMapping("/me")
	public UserResponse me(@AuthenticationPrincipal OAuth2AuthenticatedPrincipal principal) {
		return UserResponse.from(principal.getAttribute(SessionTokenIntrospector.USER));
	}

	/** Ends the current session. The token is useless afterwards. */
	@PostMapping("/logout")
	public ResponseEntity<Void> logout(BearerTokenAuthentication authentication) {
		sessions.signOut(authentication.getToken().getTokenValue());
		return ResponseEntity.noContent().build();
	}

	public record LoginRequest(
			@NotBlank(message = "username is required")
			@Size(max = 100, message = "username must be at most 100 characters")
			String username,

			@NotBlank(message = "password is required")
			@Size(max = 200, message = "password must be at most 200 characters")
			String password) {

		@Override
		public String toString() {
			return "LoginRequest[" + username + "]";
		}

	}

	public record LoginResponse(String token, Instant expiresAt, UserResponse user) {
	}

}
