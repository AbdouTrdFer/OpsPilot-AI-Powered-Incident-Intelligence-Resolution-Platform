package com.opspilot.analysis;

import static com.opspilot.persistence.JdbcValues.enumValue;
import static com.opspilot.persistence.JdbcValues.instant;
import static com.opspilot.persistence.JdbcValues.text;
import static com.opspilot.persistence.JdbcValues.timestamp;
import static com.opspilot.persistence.JdbcValues.uuid;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class JdbcAnalysisRepository implements AnalysisRepository {

	private static final TypeReference<List<Hypothesis>> HYPOTHESES = new TypeReference<>() {
	};
	private static final TypeReference<List<RecommendedStep>> STEPS = new TypeReference<>() {
	};
	private static final TypeReference<List<CitedSource>> SOURCES = new TypeReference<>() {
	};
	private static final TypeReference<List<String>> ADJUSTMENTS = new TypeReference<>() {
	};

	// Independent of the web ObjectMapper, so API formatting changes cannot alter stored audit records.
	private static final JsonMapper JSON = JsonMapper.builder().build();

	private static final RowMapper<IncidentAnalysis> ANALYSIS = (row, number) -> new IncidentAnalysis(
		uuid(row, "id"),
		uuid(row, "incident_id"),
		row.getString("provider"),
		row.getString("model"),
		row.getString("prompt_version"),
		enumValue(row, "outcome", AnalysisOutcome.class),
		row.getString("fallback_reason"),
		row.getString("summary"),
		JSON.readValue(row.getString("hypotheses_json"), HYPOTHESES),
		JSON.readValue(row.getString("next_steps_json"), STEPS),
		JSON.readValue(row.getString("sources_json"), SOURCES),
		JSON.readValue(row.getString("adjustments_json"), ADJUSTMENTS),
		row.getLong("latency_millis"),
		new TokenUsage(row.getLong("input_tokens"), row.getLong("output_tokens")),
		instant(row, "created_at"),
		feedback(row));

	private final JdbcTemplate jdbc;

	public JdbcAnalysisRepository(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public IncidentAnalysis save(IncidentAnalysis analysis) {
		jdbc.update("""
			INSERT INTO incident_analyses (id, incident_id, provider, model, prompt_version, outcome,
				latency_millis, input_tokens, output_tokens, created_at,
				fallback_reason, summary, hypotheses_json, next_steps_json, sources_json, adjustments_json)
			VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
			""",
			text(analysis.id()), text(analysis.incidentId()), analysis.provider(), analysis.model(),
			analysis.promptVersion(), text(analysis.outcome()), analysis.latencyMillis(),
			analysis.tokenUsage().inputTokens(), analysis.tokenUsage().outputTokens(), timestamp(analysis.createdAt()),
			analysis.fallbackReason(), analysis.summary(), JSON.writeValueAsString(analysis.hypotheses()),
			JSON.writeValueAsString(analysis.nextSteps()), JSON.writeValueAsString(analysis.sources()),
			JSON.writeValueAsString(analysis.guardrailAdjustments()));
		return analysis;
	}

	@Override
	public IncidentAnalysis saveFeedback(IncidentAnalysis analysis) {
		AnalysisFeedback feedback = analysis.feedback();
		jdbc.update("""
			UPDATE incident_analyses SET feedback_verdict = ?, feedback_submitted_at = ?, feedback_comment = ?
			WHERE id = ?
			""",
			text(feedback.verdict()), timestamp(feedback.submittedAt()), feedback.comment(), text(analysis.id()));
		return analysis;
	}

	@Override
	public Optional<IncidentAnalysis> findById(UUID id) {
		return jdbc.query("SELECT * FROM incident_analyses WHERE id = ?", ANALYSIS, text(id)).stream().findFirst();
	}

	@Override
	public List<IncidentAnalysis> findByIncidentId(UUID incidentId) {
		return jdbc.query("SELECT * FROM incident_analyses WHERE incident_id = ? ORDER BY created_at DESC, id",
			ANALYSIS, text(incidentId));
	}

	private static AnalysisFeedback feedback(ResultSet row) throws SQLException {
		FeedbackVerdict verdict = enumValue(row, "feedback_verdict", FeedbackVerdict.class);
		return verdict == null
			? null
			: new AnalysisFeedback(verdict, row.getString("feedback_comment"), instant(row, "feedback_submitted_at"));
	}

}
