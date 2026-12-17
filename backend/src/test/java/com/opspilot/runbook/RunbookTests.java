package com.opspilot.runbook;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

class RunbookTests {

	private static final Instant T0 = Instant.parse("2026-12-01T10:00:00Z");

	@Test
	void normalizesTagsToDistinctLowerCaseValues() {
		Runbook runbook = runbook(null, Arrays.asList(" Database ", "database", "", null, "Latency"));

		assertThat(runbook.tags()).containsExactly("database", "latency");
	}

	@Test
	void globalRunbookAppliesToEveryService() {
		Runbook global = runbook(null, List.of());

		assertThat(global.appliesTo(UUID.randomUUID())).isTrue();
	}

	@Test
	void serviceRunbookAppliesOnlyToItsService() {
		UUID serviceId = UUID.randomUUID();
		Runbook scoped = runbook(serviceId, List.of());

		assertThat(scoped.appliesTo(serviceId)).isTrue();
		assertThat(scoped.appliesTo(UUID.randomUUID())).isFalse();
	}

	@Test
	void rejectsTooManyTags() {
		List<String> tags = new ArrayList<>(IntStream.rangeClosed(0, Runbook.MAX_TAGS).mapToObj(i -> "tag" + i).toList());

		assertThatIllegalArgumentException().isThrownBy(() -> runbook(null, tags));
	}

	@Test
	void revisionKeepsIdentityAndCreationTime() {
		Runbook original = runbook(null, List.of("db"));
		Instant later = T0.plusSeconds(3600);

		Runbook revised = original.revise("New title", "new symptoms", "1. new step", List.of("DB", "pool"), later);

		assertThat(revised.id()).isEqualTo(original.id());
		assertThat(revised.createdAt()).isEqualTo(T0);
		assertThat(revised.updatedAt()).isEqualTo(later);
		assertThat(revised.tags()).containsExactly("db", "pool");
	}

	@Test
	void rejectsBlankSteps() {
		assertThatIllegalArgumentException().isThrownBy(() ->
			new Runbook(UUID.randomUUID(), null, "Title", null, "  ", List.of(), T0, T0));
	}

	private static Runbook runbook(UUID serviceId, List<String> tags) {
		return new Runbook(UUID.randomUUID(), serviceId, "Database connection pool exhausted",
			"Requests time out waiting for connections", "1. Check active connections", tags, T0, T0);
	}

}
