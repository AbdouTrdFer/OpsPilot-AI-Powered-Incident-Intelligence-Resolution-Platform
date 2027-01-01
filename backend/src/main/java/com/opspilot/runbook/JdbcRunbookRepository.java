package com.opspilot.runbook;

import static com.opspilot.persistence.JdbcValues.instant;
import static com.opspilot.persistence.JdbcValues.text;
import static com.opspilot.persistence.JdbcValues.timestamp;
import static com.opspilot.persistence.JdbcValues.uuid;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.opspilot.persistence.ConcurrentUpdateException;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JdbcRunbookRepository implements RunbookRepository {

	private final JdbcTemplate jdbc;

	public JdbcRunbookRepository(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	@Transactional
	public Runbook save(Runbook runbook) {
		Runbook stored = runbook.withVersion(runbook.version() + 1);
		if (runbook.version() == Runbook.NOT_STORED) {
			insert(stored);
		}
		else {
			update(stored, runbook.version());
			jdbc.update("DELETE FROM runbook_tags WHERE runbook_id = ?", text(stored.id()));
		}
		insertTags(stored);
		return stored;
	}

	private void insert(Runbook runbook) {
		jdbc.update("""
			INSERT INTO runbooks (id, service_id, title, created_at, updated_at, version, symptoms, steps)
			VALUES (?, ?, ?, ?, ?, ?, ?, ?)
			""",
			text(runbook.id()), text(runbook.serviceId()), runbook.title(), timestamp(runbook.createdAt()),
			timestamp(runbook.updatedAt()), runbook.version(), runbook.symptoms(), runbook.steps());
	}

	private void update(Runbook runbook, long expectedVersion) {
		int updated = jdbc.update("""
			UPDATE runbooks SET title = ?, updated_at = ?, version = ?, symptoms = ?, steps = ?
			WHERE id = ? AND version = ?
			""",
			runbook.title(), timestamp(runbook.updatedAt()), runbook.version(), runbook.symptoms(), runbook.steps(),
			text(runbook.id()), expectedVersion);
		if (updated == 0) {
			throw new ConcurrentUpdateException("runbook", runbook.id());
		}
	}

	private void insertTags(Runbook runbook) {
		List<Object[]> rows = new ArrayList<>();
		for (String tag : runbook.tags()) {
			rows.add(new Object[] {text(runbook.id()), rows.size(), tag});
		}
		if (!rows.isEmpty()) {
			jdbc.batchUpdate("INSERT INTO runbook_tags (runbook_id, tag_order, tag) VALUES (?, ?, ?)", rows);
		}
	}

	@Override
	@Transactional(readOnly = true)
	public Optional<Runbook> findById(UUID id) {
		List<String> tags = jdbc.queryForList(
			"SELECT tag FROM runbook_tags WHERE runbook_id = ? ORDER BY tag_order", String.class, text(id));
		return jdbc.query("SELECT * FROM runbooks WHERE id = ?", runbook(Map.of(id, tags)), text(id))
			.stream().findFirst();
	}

	@Override
	@Transactional(readOnly = true)
	public List<Runbook> findAll() {
		// Two queries instead of one per runbook.
		Map<UUID, List<String>> tags = new HashMap<>();
		jdbc.query("SELECT runbook_id, tag FROM runbook_tags ORDER BY runbook_id, tag_order", row -> {
			tags.computeIfAbsent(uuid(row, "runbook_id"), id -> new ArrayList<>()).add(row.getString("tag"));
		});
		return jdbc.query("SELECT * FROM runbooks ORDER BY LOWER(title), created_at, id", runbook(tags));
	}

	private static RowMapper<Runbook> runbook(Map<UUID, List<String>> tags) {
		return (row, number) -> {
			UUID id = uuid(row, "id");
			return new Runbook(
				id,
				uuid(row, "service_id"),
				row.getString("title"),
				row.getString("symptoms"),
				row.getString("steps"),
				tags.get(id),
				instant(row, "created_at"),
				instant(row, "updated_at"),
				row.getLong("version"));
		};
	}

}
