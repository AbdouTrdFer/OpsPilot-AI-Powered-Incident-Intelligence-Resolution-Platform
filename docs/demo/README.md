# Product demo

[![OpsPilot demo: incident page with AI hypotheses and citations](opspilot-demo-poster.png)](opspilot-demo.mp4)

**[Watch the demo (MP4, 2 min 26 s, 1280×720, no audio)](opspilot-demo.mp4)**

The video is a recording of the real product: the Docker Compose stack with Oracle, started from an empty
database and loaded with `scripts/seed-demo.mjs`. The alert is really sent to the webhook, and the answers
shown are the API's. Captions, the purple cursor, the highlight frames and the request panel are drawn on
top for the recording only.

> The recording runs **without an Anthropic API key**, so the analysis comes from OpsPilot's
> built-in rule-based engine, which is also the automatic fallback when Claude is unavailable. With
> `OPSPILOT_AI_PROVIDER=anthropic` and a key, the same panel shows Claude's hypotheses, the model
> name and token usage. No Claude output is shown or simulated in this video.

## Scenes and narration

The on-screen captions, in order. They can double as a voice-over script.

| # | Scene | Caption |
| --- | --- | --- |
| – | Title card | Alerts open incidents, without duplicates. Similar past incidents and the right runbook are found for you. AI root-cause hypotheses cite their evidence. People stay in control of every decision. |
| 1 | Sign-in and incident list | Viewers read, responders work on incidents, administrators manage services and users. The API enforces the roles, not just the screens. Rania is on call; the demo data holds two active incidents and five resolved ones, which are knowledge for new incidents. |
| 2 | An alert arrives | Monitoring calls an authenticated webhook that understands Prometheus Alertmanager and Grafana. Two related alerts open one incident; service, severity and title come from the alert labels. |
| 3 | The alert repeats | Monitoring systems send the same alert again and again, sometimes at the same moment. OpsPilot recognises every repeat. |
| 4 | Evidence and timeline | The alerts are already attached as evidence. Rania starts the investigation and adds a note. The timeline shows who did what, and entries are never changed or removed. |
| 5 | Related knowledge | Resolved incidents are ranked by similarity with how each was fixed (here a failover to the secondary processor), and the matching runbook is recommended. |
| 6 | AI analysis | Ranked hypotheses with sources: E is evidence, N a note, I a similar incident, R a runbook. Claims without a source get a low confidence, and invented sources are removed. |
| 7 | Guardrails and audit | Risky actions are marked as needing human approval, and text inside logs is treated as data, so a log line cannot instruct the AI. Every run keeps its sources, model, prompt version, duration and token usage. |
| 8 | Human review | Engineers rate each analysis. Ratings go on the timeline and measure how useful the AI is. |
| 9 | Resolution | An alert that stops never closes an incident by itself. A person says what fixed it, and future analyses can cite that. |
| 10 | Viewer | Viewers see the whole incident without any actions. If they call the API directly, it answers 403. |
| – | Closing card | Spring Boot, Next.js, Oracle AI Database, Claude. Alerts in, one incident out, every change attributed. Tested on real Oracle, in the browser and under load. |

## Showing it live

```bash
node scripts/start-local.mjs --reset     # or: docker compose up --build, then node scripts/seed-demo.mjs
node scripts/send-alert.mjs              # scene 2; use the --api address that start-local prints
node scripts/send-alert.mjs              # scene 3: DUPLICATE
```

## Regenerating the video

The "Full stack" workflow records it on every relevant change. Download `opspilot-demo.webm` from the run's
`full-stack-artifacts`, or record it yourself against a **freshly seeded** stack:

```bash
cd frontend
npm install --no-save playwright && npx playwright install chromium   # once
npm run demo -- http://localhost:3000 demo-output http://localhost:8080
```

Then convert it for the web:

```bash
ffmpeg -i opspilot-demo.webm -c:v libx264 -preset slow -crf 23 -pix_fmt yuv420p \
  -r 25 -movflags +faststart -an docs/demo/opspilot-demo.mp4
```

The script is `frontend/e2e/demo.mjs`; edit the `caption(...)` calls to change the narration.
