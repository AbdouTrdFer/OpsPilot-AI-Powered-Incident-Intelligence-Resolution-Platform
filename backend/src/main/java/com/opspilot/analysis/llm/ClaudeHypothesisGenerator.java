package com.opspilot.analysis.llm;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

import com.anthropic.client.AnthropicClient;
import com.anthropic.core.JsonSchemaLocalValidation;
import com.anthropic.errors.AnthropicInvalidDataException;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.errors.OverloadedException;
import com.anthropic.errors.RateLimitException;
import com.anthropic.errors.UnauthorizedException;
import com.anthropic.models.beta.AnthropicBeta;
import com.anthropic.models.beta.messages.BetaOutputConfig;
import com.anthropic.models.beta.messages.BetaStopReason;
import com.anthropic.models.beta.messages.MessageCreateParams;
import com.anthropic.models.beta.messages.StructuredContentBlock;
import com.anthropic.models.beta.messages.StructuredMessage;
import com.anthropic.models.beta.messages.StructuredMessageCreateParams;
import com.anthropic.models.beta.messages.StructuredTextBlock;
import com.opspilot.analysis.AnalysisContext;
import com.opspilot.analysis.AnalysisDraft;
import com.opspilot.analysis.AnalysisGenerationException;
import com.opspilot.analysis.GenerationResult;
import com.opspilot.analysis.Hypothesis;
import com.opspilot.analysis.HypothesisGenerator;
import com.opspilot.analysis.RecommendedStep;
import com.opspilot.analysis.TokenUsage;

/**
 * Generates hypotheses with Claude through the Anthropic Messages API.
 *
 * <p>One request per analysis: a versioned system prompt, the labelled context as untrusted data,
 * and a JSON schema the response must follow (structured outputs). Effort is configurable;
 * thinking is adaptive by default on current models. Server-side fallbacks let the API retry a
 * refused request on a fallback model.
 *
 * <p>All provider failures become {@link AnalysisGenerationException}s with safe, generic messages,
 * so the orchestrator can fall back to the rule-based generator without exposing provider details.
 */
public class ClaudeHypothesisGenerator implements HypothesisGenerator {

	public static final String PROVIDER = "anthropic";
	static final String SERVER_SIDE_FALLBACK_BETA = AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01.asString();

	private final AnthropicClient client;
	private final AiProperties.Anthropic settings;
	private final AnalysisPrompt prompt;

	public ClaudeHypothesisGenerator(AnthropicClient client, AiProperties.Anthropic settings, AnalysisPrompt prompt) {
		this.client = Objects.requireNonNull(client, "client must not be null");
		this.settings = Objects.requireNonNull(settings, "settings must not be null");
		this.prompt = Objects.requireNonNull(prompt, "prompt must not be null");
	}

	@Override
	public String provider() {
		return PROVIDER;
	}

	@Override
	public String model() {
		return settings.model();
	}

	@Override
	public String promptVersion() {
		return AnalysisPrompt.VERSION;
	}

	@Override
	public GenerationResult generate(AnalysisContext context) {
		StructuredMessage<LlmAnalysisOutput> response;
		try {
			response = client.beta().messages().create(request(context));
		}
		catch (RateLimitException exception) {
			throw new AnalysisGenerationException("AI provider rate limit reached", exception);
		}
		catch (OverloadedException exception) {
			throw new AnalysisGenerationException("AI provider is temporarily overloaded", exception);
		}
		catch (UnauthorizedException exception) {
			throw new AnalysisGenerationException("AI provider rejected the configured credentials", exception);
		}
		catch (AnthropicServiceException exception) {
			throw new AnalysisGenerationException(
				"AI provider returned HTTP " + exception.statusCode(), exception);
		}
		catch (AnthropicIoException exception) {
			throw new AnalysisGenerationException("AI provider could not be reached or timed out", exception);
		}
		catch (AnthropicInvalidDataException exception) {
			throw new AnalysisGenerationException("AI provider returned malformed output", exception);
		}

		Optional<BetaStopReason> stopReason = response.stopReason();
		if (stopReason.filter(BetaStopReason.REFUSAL::equals).isPresent()) {
			throw new AnalysisGenerationException("The model declined to analyse this incident");
		}
		if (stopReason.filter(BetaStopReason.MAX_TOKENS::equals).isPresent()) {
			throw new AnalysisGenerationException("The model response was truncated at the token limit");
		}

		LlmAnalysisOutput output = parse(response);
		TokenUsage usage = new TokenUsage(response.usage().inputTokens(), response.usage().outputTokens());
		return new GenerationResult(toDraft(output), usage, response.model().asString());
	}

	StructuredMessageCreateParams<LlmAnalysisOutput> request(AnalysisContext context) {
		StructuredMessageCreateParams.Builder<LlmAnalysisOutput> builder = MessageCreateParams.builder()
			.outputConfig(LlmAnalysisOutput.class, BetaOutputConfig.Effort.of(settings.effort()),
				JsonSchemaLocalValidation.YES)
			.model(settings.model())
			.maxTokens(settings.maxTokens())
			.system(prompt.systemPrompt())
			.addUserMessage(prompt.userMessage(context));
		if (settings.serverSideFallbacks()) {
			builder.fallbacksDefault().addBeta(SERVER_SIDE_FALLBACK_BETA);
		}
		return builder.build();
	}

	private static LlmAnalysisOutput parse(StructuredMessage<LlmAnalysisOutput> response) {
		try {
			return response.content().stream()
				.map(StructuredContentBlock::text)
				.flatMap(Optional::stream)
				.map(StructuredTextBlock::text)
				.filter(Objects::nonNull)
				.findFirst()
				.orElseThrow(() -> new AnalysisGenerationException("AI provider returned no analysis content"));
		}
		catch (AnthropicInvalidDataException exception) {
			throw new AnalysisGenerationException("AI provider returned malformed output", exception);
		}
	}

	static AnalysisDraft toDraft(LlmAnalysisOutput output) {
		List<Hypothesis> hypotheses = nullToEmpty(output.hypotheses()).stream()
			.filter(Objects::nonNull)
			.map(h -> new Hypothesis(Objects.toString(h.statement(), ""), h.confidence(), h.rationale(), h.citations()))
			.toList();
		List<RecommendedStep> steps = nullToEmpty(output.nextSteps()).stream()
			.filter(Objects::nonNull)
			.map(s -> new RecommendedStep(Objects.toString(s.action(), ""), s.reason(), s.citations()))
			.toList();
		return new AnalysisDraft(Objects.toString(output.summary(), ""), hypotheses, steps);
	}

	private static <T> List<T> nullToEmpty(List<T> values) {
		return values == null ? List.of() : values;
	}

}
