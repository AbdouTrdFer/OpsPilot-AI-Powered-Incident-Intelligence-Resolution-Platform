package com.opspilot.access;

import java.util.stream.Collectors;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Problem details for sign-in, authorization and user administration. */
class AccessExceptionHandler {

	/** Applies to every request, including those rejected before they reach a controller. */
	@RestControllerAdvice
	static class SecurityAdvice {

		@ExceptionHandler(BadCredentialsException.class)
		ResponseEntity<ProblemDetail> handleBadCredentials() {
			return unauthorized("Sign-in failed", "Invalid username or password", "Bearer");
		}

		@ExceptionHandler(AuthenticationException.class)
		ResponseEntity<ProblemDetail> handleUnauthenticated() {
			return unauthorized("Authentication required",
				"Sign in and send the session token as 'Authorization: Bearer <token>'. The session may have expired.",
				"Bearer");
		}

		@ExceptionHandler(AccessDeniedException.class)
		ResponseEntity<ProblemDetail> handleAccessDenied() {
			return problem(HttpStatus.FORBIDDEN, "Not allowed", "Your role does not allow this action");
		}

		private static ResponseEntity<ProblemDetail> unauthorized(String title, String detail, String challenge) {
			ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, detail);
			problemDetail.setTitle(title);
			return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
				.header(HttpHeaders.WWW_AUTHENTICATE, challenge)
				.body(problemDetail);
		}

	}

	@RestControllerAdvice(basePackageClasses = UserController.class)
	static class UserAdvice {

		@ExceptionHandler(UserNotFoundException.class)
		ResponseEntity<ProblemDetail> handleNotFound(UserNotFoundException exception) {
			return problem(HttpStatus.NOT_FOUND, "User not found", exception.getMessage());
		}

		@ExceptionHandler(UserConflictException.class)
		ResponseEntity<ProblemDetail> handleConflict(UserConflictException exception) {
			return problem(HttpStatus.CONFLICT, "User conflict", exception.getMessage());
		}

		@ExceptionHandler(InvalidUserException.class)
		ResponseEntity<ProblemDetail> handleInvalidUser(InvalidUserException exception) {
			return problem(HttpStatus.BAD_REQUEST, "Invalid user request", exception.getMessage());
		}

		@ExceptionHandler(MethodArgumentNotValidException.class)
		ResponseEntity<ProblemDetail> handleInvalidBody(MethodArgumentNotValidException exception) {
			// Only messages, never rejected values: the body may contain a password.
			return problem(HttpStatus.BAD_REQUEST, "Invalid user request", exception.getBindingResult().getFieldErrors()
				.stream()
				.map(error -> error.getField() + ": " + error.getDefaultMessage())
				.collect(Collectors.joining("; ")));
		}

		@ExceptionHandler(HttpMessageNotReadableException.class)
		ResponseEntity<ProblemDetail> handleUnreadable() {
			return problem(HttpStatus.BAD_REQUEST, "Invalid user request",
				"Request body is malformed or contains an unsupported value");
		}

	}

	private static ResponseEntity<ProblemDetail> problem(HttpStatus status, String title, String detail) {
		ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(status, detail);
		problemDetail.setTitle(title);
		return ResponseEntity.status(status).body(problemDetail);
	}

}
