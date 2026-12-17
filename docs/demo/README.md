# Product demo

[![OpsPilot demo: incident page with AI hypotheses and citations](opspilot-demo-poster.png)](opspilot-demo.mp4)

**[Watch the demo (MP4, 2 min 13 s, 1280×720, no audio)](opspilot-demo.mp4)**

The video is a recording of the real dashboard driving the real backend, loaded with the demo data
from `scripts/seed-demo.mjs`. Captions, the purple cursor and the highlight frames are added only
for the recording.

> The recording runs **without an Anthropic API key**, so the analysis comes from OpsPilot's
> built-in rule-based engine, which is also the automatic fallback when Claude is unavailable. With
> `OPSPILOT_AI_PROVIDER=anthropic` and a key, the same panel shows Claude's hypotheses, the model
> name and token usage. No Claude output is shown or simulated in this video.

## Scenes and narration

The on-screen captions, in order. They can double as a voice-over script.

| # | Scene | Caption |
| --- | --- | --- |
| – | Title card | OpsPilot: from incident detection to intelligent resolution. Track incidents, evidence and notes; find similar past incidents and the right runbook; get AI root-cause hypotheses that cite their evidence; keep a human in control of every decision. |
| 1 | Incident list | Every incident with its service, severity, status and detection time. The demo data holds two active incidents and five resolved ones that become knowledge for new incidents. Filters are plain links, so a filtered view can be shared with the team. |
| 2 | Incident page | Severity, status, affected service and timestamps, with the lifecycle action on the right. OpsPilot enforces OPEN → INVESTIGATING → RESOLVED. |
| 3 | Evidence and timeline | Alerts, logs, metrics, traces, deploys and config changes are attached to the incident: here a 5xx alert, a HikariPool connection timeout and a deploy three minutes earlier. A note is added live; every change is recorded on the audit timeline. |
| 4 | Related knowledge | Resolved incidents are ranked by text similarity with how each was fixed (here the earlier connection-pool outage and its rollback), and the matching runbook is recommended. |
| 5 | AI analysis | Running the analysis produces ranked hypotheses with confidence. Each explains its reasoning and cites its sources (E evidence, N note, I similar incident, R runbook); uncited claims get capped confidence and are flagged. Hovering a citation shows its source; citations to sources that do not exist are removed. |
| 6 | Guardrails and audit | A disclaimer is always shown, risky actions are marked as needing human approval, and log text is treated as data so it cannot instruct the AI. Each run records sources, provider, model, prompt version, latency and token usage. |
| 7 | Human review | The responder rates the analysis; the review goes on the timeline and feeds quality metrics. |
| 8 | Resolution | Resolving requires a summary of the fix, which becomes knowledge future analyses can cite. |
| 9 | Runbooks | Teams maintain runbooks per service or across services, with tags; everything is also available through the REST API. |
| – | Closing card | Spring Boot API, Next.js dashboard, Claude via the Anthropic Java SDK; every AI claim cites its evidence; works offline with a deterministic fallback; tested at every layer. |

## Regenerating the video

With the backend and dashboard running (see the main README), from a **freshly started** backend
so the incident list contains only the demo data:

```bash
node scripts/seed-demo.mjs
cd frontend
npm install --no-save playwright && npx playwright install chromium   # once
npm run demo -- http://localhost:3000 demo-output
ffmpeg -i demo-output/opspilot-demo.webm -c:v libx264 -preset slow -crf 24 -pix_fmt yuv420p \
  -r 25 -movflags +faststart -an ../docs/demo/opspilot-demo.mp4
```

The script is `frontend/e2e/demo.mjs`; edit the `caption(...)` calls to change the narration.
Before recording, make sure no older dashboard process is still bound to port 3000: a stale build
renders without its stylesheet.
