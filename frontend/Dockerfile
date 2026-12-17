# Production image for the OpsPilot dashboard (Next.js standalone output).
FROM node:22-bookworm-slim AS deps
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci

FROM node:22-bookworm-slim AS build
WORKDIR /app
ENV NEXT_TELEMETRY_DISABLED=1
COPY --from=deps /app/node_modules ./node_modules
COPY . .
RUN npm run build

FROM node:22-bookworm-slim AS runtime
WORKDIR /app
ENV NODE_ENV=production \
    NEXT_TELEMETRY_DISABLED=1 \
    PORT=3000 \
    HOSTNAME=0.0.0.0 \
    OPSPILOT_API_URL=http://backend:8080

RUN groupadd --system opspilot \
    && useradd --system --gid opspilot --home-dir /app --shell /usr/sbin/nologin opspilot

COPY --from=build --chown=opspilot:opspilot /app/.next/standalone ./
COPY --from=build --chown=opspilot:opspilot /app/.next/static ./.next/static

USER opspilot
EXPOSE 3000
CMD ["node", "server.js"]
