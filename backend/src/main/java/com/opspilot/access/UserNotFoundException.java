package com.opspilot.access;

public class UserNotFoundException extends RuntimeException {

	public UserNotFoundException(java.util.UUID id) {
		super("No user exists with id " + id);
	}

}
