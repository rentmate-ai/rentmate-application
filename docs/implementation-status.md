# Implementation Status

Last updated: 2026-12-13

## Milestone Progress

| Milestone | Scope | Status | Notes |
| :--- | :--- | :--- | :--- |
| **Milestone 0** | Discovery, ADRs, repo scaffold, Docker/CI, MongoDB design, health endpoints | **Done** | Verified: Atlas `V001` Mongock migration applied, Docker infra healthy, `api` / `ai-service` / `web` tests passing |
| **Milestone 1** | Identity, auth, user profile, property & listing CRUD, image upload, lifecycle, moderation | **Done** | Argon2id auth, JWT/refresh rotation, encrypted private addresses, MinIO presigned uploads, listing lifecycle, reports/admin moderation, Next.js auth & wizard UI |
| **Milestone 2** | India-wide fuzzy location search, geocoding adapter, structured search, favorites, saved searches | **Done** | Atlas Search + deterministic fuzzy/alias/PIN matcher, Google/Nominatim geocoder fallback, currency-safe structured & geo search, facets, map pins, compare, favorites, saved searches, explainable recommendations |
| **Milestone 3** | AI conversational search, tool calling, grounded explanations, eval suite | **Done** | Gemini/OpenAI abstraction + deterministic/outage fallback, English/Hinglish filter extraction, follow-up state, prompt-injection defense, Atlas Vector Search helper + index JSON, `/ai` UI, eval suite |
| **Milestone 4** | Authorized aggregator connectors, normalization, dedupe, freshness | **Done** | Connector framework, JSON/RSS adapters with SSRF guard, normalization & confidence scoring, layered dedupe, hourly scheduler, admin sources/runs/metrics console, `V005` Atlas indexes |
| **Milestone 5** | Proactive notifications, replacement matching, multi-locale readiness | **Done** | Outbox & deduplicated saved-search alerts, notification preferences, inquiries & user blocking, replacement/flatmate matcher, dated FX conversion, GDPR data export, `V006` Atlas migration |
| **Milestone 6** | Load/security testing, observability, runbooks, production launch | **Done** | Rate limiting, CSP/security headers, Prometheus metrics, freshness expiry worker, operational runbooks, India launch checklist, Playwright E2E specs, production build verified |

## Active Environment Decisions

- **Database:** MongoDB Atlas (replaces PostgreSQL + PostGIS + pgvector in original draft)
- **Backend Build Tool:** Apache Maven (`apps/api`)
- **Launch Market:** India (`IN`, all cities/towns/localities, `INR`, `en-IN`, `Asia/Kolkata`) on a global-ready schema
- **Location Search:** Layered MongoDB Atlas Search (`fuzzy` + `autocomplete` + `synonyms`) + `2dsphere` geo queries + Geocoding Provider abstraction + LLM query normalization
