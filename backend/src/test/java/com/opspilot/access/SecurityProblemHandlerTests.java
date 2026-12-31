package com.opspilot.access;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.servlet.FilterChain;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.ModelAndView;

class SecurityProblemHandlerTests {

	private final HandlerExceptionResolver resolver = (request, response, handler, exception) -> {
		if (exception instanceof CannotCreateTransactionException) {
			response.setStatus(503);
			return new ModelAndView();
		}
		return null;
	};

	private final MockHttpServletResponse response = new MockHttpServletResponse();

	@Test
	void reportsAnOutageDuringTheSessionLookup() throws Exception {
		filter(new CannotCreateTransactionException("database is down"));

		assertThat(response.getStatus()).isEqualTo(503);
	}

	@Test
	void doesNotHideOtherDatabaseErrors() {
		assertThatThrownBy(() -> filter(new DataIntegrityViolationException("bug")))
			.isInstanceOf(DataIntegrityViolationException.class);
	}

	private void filter(RuntimeException failure) throws Exception {
		FilterChain chain = (request, response) -> {
			throw failure;
		};
		new SecurityProblemHandler(resolver).storageOutageFilter()
			.doFilter(new MockHttpServletRequest(), response, chain);
	}

}
