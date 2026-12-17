## Summary

<!-- What changes and why. Link the issue if there is one. -->

## Type of change

- [ ] Feature
- [ ] Bug fix
- [ ] Refactor / chore
- [ ] Documentation
- [ ] CI / build

## Validation

- [ ] Backend: `cd backend && ./mvnw verify` (tests + coverage gate)
- [ ] Frontend: `cd frontend && npm run lint && npm run typecheck && npm test && npm run build`
- [ ] End-to-end: `npm run e2e` against a running stack (UI or API flow changes)
- [ ] AI changes: rule-based evaluation passes; prompt version bumped if the prompt changed

## AI safety checklist (only for analysis / prompt / provider changes)

- [ ] Every hypothesis and step remains citation-backed and guardrails still apply
- [ ] Untrusted incident text is still escaped before reaching the prompt
- [ ] No secrets, API keys or real incident data in code, tests, fixtures or logs
- [ ] The deterministic fallback still works with the provider disabled

## Docs

- [ ] README / docs / ADRs / CHANGELOG updated where behavior changed
