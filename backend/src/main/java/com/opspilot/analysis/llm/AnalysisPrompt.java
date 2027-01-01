package com.opspilot.analysis.llm;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Objects;

import com.opspilot.analysis.AnalysisContext;
import com.opspilot.analysis.ContextSource;
import com.opspilot.incident.Incident;

/**
 * Versioned prompt for LLM incident analysis.
 *
 * <p>The system prompt lives in {@code prompts/incident-analysis-v1.txt}. The user message renders
 * the incident and its labelled sources inside {@code <incident>} and {@code <sources>} blocks.
 * Angle brackets in untrusted text are escaped so data cannot close a block early or inject new
 * tags (a common prompt-injection technique).
 */
public final class AnalysisPrompt {

	public static final String VERSION = "incident-analysis-v1";
	private static final String SYSTEM_PROMPT_RESOURCE = "/prompts/" + VERSION + ".txt";

	private final String systemPrompt;

	public AnalysisPrompt() {
		this.systemPrompt = loadResource(SYSTEM_PROMPT_RESOURCE);
	}

	public String systemPrompt() {
		return systemPrompt;
	}

	public String userMessage(AnalysisContext context) {
		Incident incident = context.incident();
		StringBuilder message = new StringBuilder(4_096);
		message.append("Analyse the following incident.\n\n<incident>\n")
			.append("title: ").append(escape(incident.title())).append('\n')
			.append("service: ").append(escape(context.serviceName())).append('\n')
			.append("severity: ").append(incident.severity()).append('\n')
			.append("status: ").append(incident.status()).append('\n')
			.append("detected_at: ").append(DateTimeFormatter.ISO_INSTANT.format(incident.createdAt())).append('\n')
			.append("description: ").append(escape(Objects.toString(incident.description(), "(none)"))).append('\n')
			.append("</incident>\n\n<sources>\n");
		if (context.sources().isEmpty()) {
			message.append("(no evidence, notes, similar incidents, or runbooks are available)\n");
		}
		for (ContextSource source : context.sources()) {
			message.append("<source label=\"").append(source.label())
				.append("\" kind=\"").append(source.kind()).append('"')
				.append(" title=\"").append(escapeAttribute(source.title())).append('"');
			if (source.timestamp() != null) {
				message.append(" time=\"").append(DateTimeFormatter.ISO_INSTANT.format(source.timestamp())).append('"');
			}
			if (source.score() != null) {
				message.append(" similarity=\"").append(String.format(Locale.ROOT, "%.2f", source.score())).append('"');
			}
			message.append(">\n").append(escape(source.content())).append("\n</source>\n");
		}
		message.append("</sources>\n\nValid citation labels: ")
			.append(context.labels().isEmpty() ? "(none)" : String.join(", ", context.labels()))
			.append("\nReturn your analysis in the required JSON format.");
		return message.toString();
	}

	static String escape(String text) {
		return text == null ? "" : text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}

	static String escapeAttribute(String text) {
		return escape(text).replace("\"", "&quot;").replace('\n', ' ');
	}

	private static String loadResource(String path) {
		try (InputStream stream = AnalysisPrompt.class.getResourceAsStream(path)) {
			if (stream == null) {
				throw new IllegalStateException("Missing prompt resource " + path);
			}
			return new String(stream.readAllBytes(), StandardCharsets.UTF_8).strip();
		}
		catch (IOException exception) {
			throw new UncheckedIOException(exception);
		}
	}

}
