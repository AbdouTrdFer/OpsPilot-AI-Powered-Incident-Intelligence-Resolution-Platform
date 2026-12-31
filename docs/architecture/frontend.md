# Dashboard architecture

The dashboard (`frontend/`) is a Next.js 16 App Router application written in TypeScript with
Tailwind CSS 4. It is a thin, server-rendered client of the OpsPilot API.
The decision to keep all data access on the server is recorded in
[ADR 0003](../adr/0003-server-side-dashboard-data-access.md).

## Principles

1. **The browser never calls the API.** Pages are Server Components that fetch on the server, and
   every mutation is a Server Action. The API URL (`OPSPILOT_API_URL`) stays server-side, the
   backend does not need to be reachable from browsers, and the session token never reaches scripts in
   the browser.
2. **Always fresh.** Incident data changes constantly, so nothing is cached: `cacheComponents` is
   enabled and every data-dependent component is rendered inside a `<Suspense>` boundary, which
   streams it on each request while the static shell (header, headings, forms without data) is
   prerendered.
3. **Works without client JavaScript where possible.** Filters are plain `GET` forms; Server
   Action forms submit natively and are progressively enhanced with pending state and inline
   errors.
4. **AI output is always labelled.** The analysis panel always shows the disclaimer, the provider
   and model, which claims are uncited, and when the deterministic fallback was used.

## Structure

```text
src/
  app/
    layout.tsx                    document shell, footer disclaimer
    actions.ts                    every Server Action (mutations)
    login/page.tsx                sign-in
    (dashboard)/                  everything behind sign-in
      layout.tsx                  navigation, signed-in user, sign-out
      page.tsx                    landing page
      incidents/page.tsx          list with service/status/severity filters and pagination
      incidents/new/page.tsx      declare an incident
      incidents/[incidentId]/     detail: header, analysis, evidence, timeline, lifecycle, related
      services/page.tsx           services and registration
      runbooks/page.tsx           runbooks, tag filter, creation
      users/page.tsx              user administration
  proxy.ts                        redirects visitors without a session
  components/
    allowed.tsx                   shows its children to a minimum role
    action-form.tsx               client wrapper: useActionState, pending state, inline errors
    analysis-panel.tsx            run/re-run, hypotheses, citations, sources, feedback
    related-panel.tsx             similar incidents and runbook recommendations
    badges.tsx, fields.tsx, api-error.tsx, skeleton.tsx
  lib/
    api.ts                        typed server-side API client, ApiError from problem details
    session.ts, user.ts           session cookie, current user and role checks
    types.ts                      response types mirroring the backend records
    forms.ts                      FormData parsers mirroring backend validation limits
    format.ts                     dates, confidence, lifecycle helpers, styles
e2e/smoke.mjs                     Playwright end-to-end smoke test
```

## Data flow

**Read.** A page renders a static shell and a `<Suspense>` child. The child awaits route params,
calls `api.*` (plain `fetch`, no caching) and renders. API failures render `ApiErrorNotice`
instead of crashing the page; an unknown incident renders the route's `not-found.tsx`. The
incident page streams three independent sections (detail, analysis, related knowledge), so a slow
analysis request never blocks the rest.

**Write.** `ActionForm` wraps a Server Action with `useActionState`. The action parses the
`FormData` with the matching `lib/forms.ts` parser (same limits as the backend's bean validation),
calls the API and returns `{ error }`. On success it calls `refresh()` (from `next/cache`) so the
current page re-renders with new data; creating an incident revalidates the list and redirects to
the new incident. Backend problem details are shown to the user as-is; network failures become a
generic message.

**Sign-in.** `signInAction` exchanges the credentials for an API token and stores it in an `HttpOnly`
cookie; `lib/api.ts` forwards it on every call. `proxy.ts` redirects visitors without a cookie before
anything renders, which is a convenience, not a check: the API validates the token each time. When it
answers `401`, pages and actions redirect to `/login`; when it cannot answer, the page reports the outage
and the session is kept. `currentUser()` is read once per request, and `Allowed` or `allows()` hide
controls the role cannot use. The rules themselves are only in the API
([ADR 0005](../adr/0005-sessions-and-roles.md)).

## Configuration

| Variable | Default | Purpose |
| --- | --- | --- |
| `OPSPILOT_API_URL` | `http://localhost:8080` (`http://backend:8080` in the image) | Backend base URL, read on the server at request time |
| `OPSPILOT_COOKIE_SECURE` | `true` | `false` lets the session cookie travel over plain HTTP; only for test networks (`http://localhost` works without it) |
| `PORT` / `HOSTNAME` | `3000` / `0.0.0.0` in the image | Listen address of the standalone server |

## Build and deployment

`next.config.ts` sets `output: "standalone"`. `frontend/Dockerfile` builds that bundle into a
non-root `node:26-bookworm-slim` image; Compose runs it read-only with tmpfs for `/tmp` and
`.next/cache`, and starts it only after the backend healthcheck passes.

## Testing

| Layer | Tool | Location |
| --- | --- | --- |
| Pure logic (API client, parsers, formatting) | vitest | `src/lib/*.test.ts` |
| Server Actions with the API and Next.js mocked | vitest | `src/app/actions.test.ts` |
| Types and lint | `next typegen && tsc`, ESLint | `npm run typecheck`, `npm run lint` |
| Full responder flow in a browser | Playwright | `e2e/smoke.mjs` (`npm run e2e`) |
| Error, conflict and outage paths in a browser | Playwright | `e2e/edge-cases.mjs` (`npm run e2e:edge`) |
| Sign-in, roles, user administration and revocation in a browser and against the API | Playwright | `e2e/roles.mjs` (`npm run e2e:roles`) |
| Alerts from the webhook to the responder's screen | Playwright | `e2e/alerts.mjs` (`npm run e2e:alerts`) |
| Captioned product demo recording | Playwright | `e2e/demo.mjs` (`npm run demo`), see `docs/demo/` |

The smoke test registers a service, creates a runbook, resolves a historical incident, declares a
new one, attaches evidence, adds a note, checks retrieval, runs an analysis (asserting the
disclaimer and citation chips), reviews it, resolves the incident and filters the list. It also fails
if any stylesheet or script fails to load. CI runs it, and the edge-case checks, against a real
backend and the standalone server the image ships, on every frontend change.

An unknown incident id renders the not-found page with HTTP 200, not 404: the page streams, so the
status line is sent before the lookup fails (Next.js adds a `noindex` tag in that case).

## Known limitations

- Analysis is a synchronous request: with Claude it can take tens of seconds, shown as
  "Analyzing…". Streaming is on the roadmap.
- No optimistic updates; every mutation waits for the API, which keeps the UI honest about
  failures.
