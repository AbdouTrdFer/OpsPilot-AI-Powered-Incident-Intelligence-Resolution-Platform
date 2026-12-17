# ADR 0003: Server-side data access for the dashboard

- Status: Accepted
- Date: 2026-12-17

## Context

OpsPilot needs a dashboard for responders. The API is a Spring Boot service without
authentication yet, running as a single instance with in-memory storage. Incident data changes
constantly and must never be shown stale during an incident. Future versions will add
authentication and possibly service-to-service credentials.

Two common shapes for a React dashboard were considered:

1. **Browser-side fetching**: a client-rendered app calls the API directly from the browser.
2. **Server-side fetching**: a Next.js App Router app renders on the server, reads with Server
   Components and writes with Server Actions; the browser only talks to the dashboard.

## Decision

Use Next.js App Router with server-side data access only:

- Server Components call the API through a typed client (`src/lib/api.ts`); Server Actions perform
  every mutation (`src/app/actions.ts`). No component calls the API from the browser.
- The API base URL is a server-only variable (`OPSPILOT_API_URL`), read at request time.
- `cacheComponents` is enabled and all API reads happen inside `<Suspense>` boundaries without
  caching, so every request sees current data while the static shell is prerendered.
- Forms are validated twice: in the dashboard for immediate feedback (limits mirror the backend's
  bean validation) and authoritatively in the API.

## Consequences

Positive:

- The API does not need to be reachable from browsers; CORS stays a development convenience
  (`OPSPILOT_CORS_ALLOWED_ORIGINS`) rather than a production requirement.
- Future API credentials (service tokens, mTLS) can live on the dashboard server and never reach a
  browser.
- No client-side data layer, caching library or state management; pages are simple async
  components and most interactions work without client JavaScript.
- API problem details map directly to inline form errors.

Negative:

- Every navigation that needs data is a server round trip; there are no optimistic updates.
- The dashboard server becomes a component to deploy and scale (it is stateless, so this is cheap).
- Long requests, such as Claude analyses that take tens of seconds, hold a Server Action open;
  streaming or asynchronous analysis jobs are on the roadmap.

## Revisit when

- Real-time updates are needed (for example, a live incident timeline). Server-Sent Events or
  WebSockets would add a browser-to-backend channel and require authentication first.
- Analysis latency makes synchronous Server Actions a poor experience.
