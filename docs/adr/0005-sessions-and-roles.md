# ADR 0005: Database-backed sessions and three roles

- Status: Accepted
- Date: 2026-12-31

## Context

OpsPilot holds operational data and lets people change it, so it must know who is calling and what
they may do. Constraints:

- the dashboard's server makes every API call (ADR 0003); scripts and other clients call the API directly;
- several backend replicas may run at once (ADR 0004), so nothing may live in one process;
- during an incident, removing somebody's access must work immediately;
- there is no company identity provider yet.

## Decision

**Sessions.** `POST /api/v1/auth/login` exchanges a username and password for a random 256-bit token.
Clients send it as `Authorization: Bearer …`. Oracle stores only the token's SHA-256, its user and its
expiry (12 hours by default). Spring Security's opaque-token support resolves it on every request.

**Passwords** are stored with BCrypt through Spring's delegating encoder, which records the algorithm so
it can be replaced later. Every failed sign-in gives the same answer and verifies a hash, whether or not
the user exists.

**Roles** include each other: `ADMIN` ⊃ `RESPONDER` ⊃ `VIEWER`. Viewers read. Responders work on incidents,
evidence, analyses and runbooks. Administrators also register services and manage users. The rules are in
one place (`SecurityConfiguration`) and default to denying: a new endpoint under `/api/v1` needs at least
`RESPONDER` to write, and anything outside it is refused.

**The first administrator** comes from `OPSPILOT_ADMIN_PASSWORD` and is only created, or restored, while no
enabled administrator exists. There is no default password.

**The dashboard** keeps the token in an `HttpOnly`, `Secure`, `SameSite=Lax` cookie and forwards it from
the server. It hides what a role cannot use, but only the API enforces it.

**The timeline** records the username behind every entry.

## Alternatives

| Alternative | Why not |
| --- | --- |
| Self-contained JWTs | They stay valid until they expire, so sign-out, disabling a user or changing a role would need a revocation list, which is the same database lookup plus a signing key to protect and rotate |
| Server-side HTTP session cookies on the API | Needs CSRF protection and a shared session store, and suits scripts and other clients badly |
| External identity provider (OIDC) | The right long-term answer for a company, but it would make a local setup depend on another system. The API already uses the resource-server model, so replacing the introspector is a contained change |
| Per-incident or per-team permissions | No requirement yet, and every rule adds a way to lock out a responder during an incident |

## Consequences

- One indexed lookup per request. That is negligible next to the queries each request already makes.
- If the database is down nobody can be authenticated; requests get `503`, not `401`, so clients do not
  sign users out.
- Changing a password or disabling a user ends their sessions. A role change applies to open sessions.

## Known limitations

- No rate limiting on sign-in. Limit `POST /api/v1/auth/login` at the reverse proxy before exposing
  OpsPilot beyond a trusted network. BCrypt only slows guessing down.
- No password reset by e-mail, no second factor and no self-service password change: an administrator sets
  new passwords.
- TLS is expected to end at a reverse proxy.
