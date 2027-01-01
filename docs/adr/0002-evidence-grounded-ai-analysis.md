# ADR 0002: Evidence-grounded AI incident analysis

- Status: Accepted
- Date: 2026-12-17

## Context

OpsPilot's product goal is to shorten investigation time by answering: what is failing, which
evidence matters, has this happened before, which runbook applies, and what is the most likely
root cause. The core incident workflow (services, incidents, lifecycle, timeline, evidence,
runbooks) now works end to end, which is the precondition `AGENTS.md` sets before AI work begins.

Large language models can draft root-cause hypotheses from incident context, but they can also
invent causes, cite evidence that does not exist, or follow instructions hidden inside log text.
They are external dependencies with latency, cost, rate limits, and outages. Incident management
must keep working when the model is unavailable.

## Decision

Add an `analysis` module inside the Spring Boot modular monolith with these rules:

1. **Retrieval first, generation second.** Similar resolved incidents and applicable runbooks are
   retrieved with a deterministic, in-process TF-IDF cosine similarity. This needs no extra
   infrastructure and gives reproducible results. Oracle AI Vector Search can replace the scorer
   later behind the same interface once Oracle persistence exists.
2. **Explicit context with citation labels.** The analysis context lists every piece of evidence,
   timeline note, similar incident, and runbook with a short label (`E1`, `N1`, `I1`, `R1`).
   Generators may only cite those labels.
3. **Provider port with a deterministic fallback.** A `HypothesisGenerator` interface has two
   implementations:
   - a rule-based generator that always works offline; and
   - a Claude generator that calls the Anthropic Messages API through the official
     `anthropic-java` SDK, requesting schema-constrained JSON (structured outputs).
   When the provider is disabled, times out, refuses, or returns unusable output, the
   orchestrator records the reason and falls back to the rule-based result.
4. **Guardrails after generation.** Citations that do not resolve to context labels are removed,
   confidence values are clamped to `[0, 1]`, hypotheses without supporting citations are
   down-weighted, and the number of hypotheses and steps is bounded.
5. **Prompt-injection hardening.** Incident text, evidence, and runbooks are untrusted data. They
   are placed inside delimited data blocks, the system prompt instructs the model to treat them
   as data, and input sizes are bounded.
6. **Auditable records.** Every analysis stores provider, model, prompt version, the evidence
   labels it used, the result, fallback reason, latency, token usage, and timestamps. No API keys
   or secrets are stored. Engineers record feedback (`ACCEPTED`, `PARTIALLY_HELPFUL`, `REJECTED`).
7. **Human in the loop.** Output is labelled as a hypothesis. OpsPilot never executes remediation.

The LLM provider is off by default (`OPSPILOT_AI_PROVIDER=none`). Enabling Claude requires
`OPSPILOT_AI_PROVIDER=anthropic` and an `ANTHROPIC_API_KEY` supplied through the environment.

## Alternatives considered

| Option | Why not now |
| --- | --- |
| Separate Python AI service | No ML runtime is needed yet; a network hop adds failure modes without benefit. Revisit for anomaly detection (Phase 3). |
| Embeddings + vector database now | Requires new infrastructure before persistence exists. TF-IDF is a measurable baseline to beat. |
| Multi-agent / tool-calling agent | Out of MVP scope; a single constrained, auditable call is easier to evaluate and secure. |
| Raw HTTP instead of the SDK | The official SDK handles retries, typed errors, and structured output schemas. |

## Consequences

- Analyses are always available, with clearly marked lower confidence when only the rule-based
  generator ran.
- Model quality can be compared against the deterministic baseline using the same context and
  the same guardrails.
- Similarity is lexical; synonyms and paraphrases are not matched until embeddings are added.
- Analyses were stored in memory at first; since [ADR 0004](0004-oracle-persistence.md) they are stored in Oracle.
