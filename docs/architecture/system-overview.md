# System Overview

RentMate AI is structured as a modular monolith backend (`apps/api`), a dedicated AI orchestration service (`apps/ai-service`), a Next.js frontend (`apps/web`), and asynchronous worker queues — backed by **MongoDB Atlas**.

## Logical Architecture

```mermaid
flowchart TD
    U[Web Browser] --> FE[Next.js Web App - apps/web]
    FE --> API[Spring Boot API - apps/api]
    FE --> AI[FastAPI AI Service - apps/ai-service]

    API --> MONGO[(MongoDB Atlas: Data + 2dsphere + Atlas Search + Vector Search)]
    API --> REDIS[(Redis: Cache & Rate Limits)]
    API --> OBJ[(S3 / MinIO Object Storage)]
    API --> Q[RabbitMQ Message Broker]

    AI --> API
    AI --> MONGO
    AI --> REDIS
    AI --> LLM[LLM & Embedding Provider]

    Q --> W[Async Workers: Ingestion / Images / Embeddings / Alerts]
    W --> MONGO
    W --> OBJ
    W --> MAIL[Email / Notification Provider]
```

## Service Responsibilities

1. **`apps/web` (Next.js / TypeScript / Tailwind):**
   - Responsive mobile-first UI, SSR/ISR listing pages, search & map views, listing wizard, AI chat SSE streaming UI, admin console.
   - Multi-currency and `en-IN` locale formatting.
2. **`apps/api` (Java Spring Boot / Maven):**
   - Authoritative REST API (`/api/v1`), JWT + refresh session auth, RBAC & ownership enforcement.
   - Listing lifecycle, media presigned uploads, structured & geo search, saved searches, inquiries, moderation, ingestion orchestration, outbox events.
   - Mongock schema/index migrations.
3. **`apps/ai-service` (Python FastAPI):**
   - Conversational requirement extraction, follow-up filter state, grounded tool calls back to `apps/api` / MongoDB read layer, hybrid semantic re-ranking via Atlas Vector Search, and match explanations.
   - Strict prompt-injection defenses and deterministic fallback when LLM provider is unavailable.
4. **Workers & Scheduler (Spring Boot / Worker modules via RabbitMQ):**
   - Idempotent ingestion consumers, image processing (EXIF strip, thumbnails), embedding generation, freshness/expiry checks, and deduplicated saved-search alerts.
