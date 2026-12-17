# OpsPilot dashboard

Next.js (App Router) dashboard for the OpsPilot API. Server Components read from the Spring Boot
backend and Server Actions perform mutations, so the browser never calls the API directly and no
business rules are duplicated here.

## Run

```bash
npm install
OPSPILOT_API_URL=http://localhost:8080 npm run dev
```

Open http://localhost:3000. Start the backend first (see the repository README).

## Verify

```bash
npm run lint
npm run typecheck
npm test
npm run build
```
