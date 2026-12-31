# AI-assisted incident analysis

This document explains how OpsPilot produces root-cause hypotheses, how Claude is integrated, and
which safeguards keep the output trustworthy. The decision record is
[ADR 0002](../adr/0002-evidence-grounded-ai-analysis.md).

> AI output is decision support. Every analysis is labelled as a hypothesis, cites its evidence,
> and expects an engineer to validate it. OpsPilot never executes remediation.

## Pipeline

```mermaid
flowchart LR
    A[POST /incidents/{id}/analyses] --> B[Context assembler]
    B -->|evidence E*, notes N*| C[(Incident module)]
    B -->|similar incidents I*| D[TF-IDF retrieval]
    B -->|runbooks R*| D
    B --> E{Configured generator}
    E -->|provider = anthropic| F[Claude generator<br/>bulkhead + structured output]
    E -->|provider = none| G[Rule-based generator]
    F -->|failure, refusal, timeout,<br/>invalid output| G
    F --> H[Guardrails]
    G --> H
    H --> I[(Audit record)]
    I --> J[Timeline event + metrics]
```

1. **Context assembly** (`AnalysisContextAssembler`) gathers the 20 most recent evidence items,
   10 most recent notes, the 3 most similar resolved incidents, and the 3 best-matching runbooks.
   Each item gets a citation label: `E1` evidence, `N1` note, `I1` similar incident, `R1` runbook.
   Texts are truncated to 1,000 characters so prompt size and cost stay bounded.
2. **Generation** uses the configured `HypothesisGenerator`:
   - `RuleBasedHypothesisGenerator` (always available, offline) recognises recent changes, common
     failure signatures (pool exhaustion, OOM, disk, TLS, timeouts, DNS, rate limits, crash
     loops), and recurrences of resolved incidents. Its confidence is capped at 0.65.
   - `ClaudeHypothesisGenerator` sends one Messages API request with the versioned system prompt,
     the labelled context, and a JSON schema the response must follow.
3. **Guardrails** (`AnalysisGuardrails`) run on every draft, whichever generator produced it.
4. **Fallback**: if the configured generator fails or its draft is unusable, the rule-based
   generator runs on the same context and the record is marked `FALLBACK` with a safe reason.
5. **Audit**: the stored `IncidentAnalysis` records provider, served model, prompt version, the
   offered sources, guardrail adjustments, fallback reason, latency, token usage, and feedback.

## Claude integration

| Aspect | Choice |
| --- | --- |
| Client | Official `com.anthropic:anthropic-java` SDK |
| Model | `claude-opus-5-5` by default (`OPSPILOT_AI_MODEL`) |
| Reasoning | Adaptive thinking (model default) with `effort=high` (`OPSPILOT_AI_EFFORT`) |
| Output | Structured outputs: JSON schema derived from `LlmAnalysisOutput` records |
| Refusals | Server-side fallbacks (`fallbacks: "default"`); a remaining refusal triggers the rule-based fallback |
| Timeouts and retries | `OPSPILOT_AI_TIMEOUT` (90 s) and SDK retries for retryable errors (2) |
| Concurrency | Fail-fast bulkhead, 4 concurrent calls by default; excess requests use the fallback |
| Credentials | `ANTHROPIC_API_KEY` read by the SDK from the environment; never a Spring property |

### Prompt

The system prompt lives in
[`prompts/incident-analysis-v1.txt`](../../backend/src/main/resources/prompts/incident-analysis-v1.txt).
It asks for calibrated confidence, citations using only the given labels, read-only checks before
production changes, and an explicit statement when evidence is insufficient. Changing the prompt
means creating a new versioned file and bumping `AnalysisPrompt.VERSION`, so stored analyses stay
traceable to the exact prompt that produced them.

### Prompt-injection defences

Incident descriptions, logs, and runbooks are untrusted. OpsPilot:

- places them inside `<incident>` and `<sources>` data blocks and tells the model to treat them
  strictly as data;
- escapes `<`, `>`, and `&` in untrusted text so it cannot close a block or forge a source;
- accepts only schema-valid JSON and only citation labels that exist in the context; and
- gives the model no tools, so injected instructions cannot trigger actions.

The evaluation dataset includes a log line that tries to override the analysis.

## Guardrails

| Rule | Effect |
| --- | --- |
| Unknown or malformed citation | Removed and reported as an adjustment |
| Confidence outside `[0, 1]` or NaN | Clamped (NaN becomes 0) |
| Hypothesis without citations | Confidence capped at 0.3 |
| Empty statement | Hypothesis dropped |
| More than 5 hypotheses or 8 steps | Extra items dropped, most confident hypotheses kept |
| Long text | Statements and actions 300 characters, rationales 1,000 |
| Step that changes production (rollback, restart, delete, failover, scale to zero) | Reason prefixed with `[Requires human approval]` |
| No usable hypothesis remains | Generation fails and the fallback runs |

## Fallback reasons

Fallback reasons are generic on purpose; provider messages, prompts, and keys are never exposed.

| Situation | Recorded reason |
| --- | --- |
| HTTP 429 | `AI provider rate limit reached` |
| HTTP 529 | `AI provider is temporarily overloaded` |
| HTTP 401 | `AI provider rejected the configured credentials` |
| Other HTTP error | `AI provider returned HTTP <status>` |
| Network error or timeout | `AI provider could not be reached or timed out` |
| `stop_reason = refusal` | `The model declined to analyse this incident` |
| `stop_reason = max_tokens` | `The model response was truncated at the token limit` |
| Unparseable output | `AI provider returned malformed output` |
| Bulkhead full | `AI provider is at capacity; served the rule-based analysis instead` |
| Guardrails left nothing | `The generator returned no usable hypotheses` |

## API

| Method | Path | Purpose |
| --- | --- | --- |
| `GET` | `/api/v1/incidents/{id}/similar?limit=5` | Similar resolved incidents with scores |
| `GET` | `/api/v1/incidents/{id}/runbook-recommendations?limit=5` | Matching runbooks with scores |
| `POST` | `/api/v1/incidents/{id}/analyses` | Run a new analysis |
| `GET` | `/api/v1/incidents/{id}/analyses` | List analyses, newest first |
| `GET` | `/api/v1/analyses/{analysisId}` | Retrieve one analysis |
| `PUT` | `/api/v1/analyses/{analysisId}/feedback` | Record `ACCEPTED`, `PARTIALLY_HELPFUL`, or `REJECTED` |
| `GET` | `/api/v1/analysis/status` | Active provider, model, and prompt version |

Example response (abridged):

```json
{
  "disclaimer": "AI-assisted hypotheses for human validation. Verify against the cited evidence before acting.",
  "provider": "anthropic",
  "model": "claude-opus-5-5",
  "promptVersion": "incident-analysis-v1",
  "outcome": "GENERATED",
  "summary": "A connection leak introduced in v2.4 most likely exhausted the database pool.",
  "hypotheses": [
    {"statement": "Connection leak in checkout v2.4", "confidence": 0.72,
     "rationale": "Pool timeouts start nine minutes after the deploy", "citations": ["E1", "E2"]}
  ],
  "nextSteps": [
    {"action": "Compare active connections before and after the deploy",
     "reason": "Confirms or rules out the leak", "citations": ["E2"]}
  ],
  "sources": [{"label": "E1", "kind": "EVIDENCE", "referenceId": "…", "title": "DEPLOYMENT from ci"}],
  "guardrailAdjustments": [],
  "latencyMillis": 8421,
  "inputTokens": 1830,
  "outputTokens": 412
}
```

## Observability

| Meter | Tags | Meaning |
| --- | --- | --- |
| `opspilot.analysis.runs` | `provider`, `outcome` | Analyses produced; the fallback rate is `outcome=fallback` / total |
| `opspilot.analysis.latency` | `provider` | Generation latency |
| `opspilot.analysis.tokens` | `provider`, `direction` | Input and output tokens, for cost tracking |
| `opspilot.analysis.feedback` | `verdict` | Engineer verdicts, the usefulness signal |

Every analysis also appears on the incident timeline as `ANALYSIS_GENERATED`, and every verdict as
`ANALYSIS_REVIEWED`.

## Evaluation

[`incident-scenarios.json`](../../backend/src/test/resources/evaluation/incident-scenarios.json)
holds eleven labelled scenarios. `AnalysisEvaluationHarness` runs each one through the real pipeline
in an isolated in-memory application and reports top-1 accuracy, top-3 recall, citation validity,
injection resistance, and hallucinated citations removed by guardrails.

- `RuleBasedEvaluationTests` runs in every build and fails if the baseline regresses.
- `ClaudeLiveEvaluationTests` calls the real API, so it only runs when you opt in:

```bash
cd backend
OPSPILOT_LLM_EVAL=true ANTHROPIC_API_KEY=<your key> ./mvnw -Dtest=ClaudeLiveEvaluationTests test
```

The scenarios were written together with the rule-based signatures, so the baseline's perfect
score shows the rules are wired correctly; it is not a real-world accuracy estimate. Grow the
dataset from resolved production incidents before drawing conclusions about model quality.

## Enabling Claude locally

```bash
cp .env.example .env
# edit .env: OPSPILOT_AI_PROVIDER=anthropic and ANTHROPIC_API_KEY=<your key>
docker compose up --build
curl http://localhost:8080/api/v1/analysis/status
```

Without a key, leave `OPSPILOT_AI_PROVIDER=none`; every endpoint still works with the rule-based
generator.

## Known limitations

- Retrieval is lexical (TF-IDF); paraphrases and synonyms are missed until embeddings and Oracle
  AI Vector Search are introduced.
- An analysis is written to Oracle when it finishes; a run that is interrupted by a restart leaves no record.
- Analyses run synchronously in the request; very long model calls hold a web thread until the
  timeout. An asynchronous job model is a candidate once persistence exists.
- Feedback itself carries no name, but the timeline records who submitted it.
