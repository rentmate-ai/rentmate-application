# ADR 0003: Modular Monolith Core API & Monorepo

- **Status:** Accepted
- **Date:** 2026-12-13

## Context

RentMate AI requires rapid vertical-slice delivery across web UI, core transactional marketplace APIs, async workers, and AI tool-calling orchestration.

## Decision

- Organize the codebase as a single monorepo (`apps/web`, `apps/api`, `apps/ai-service`, `packages/*`, `infra/*`).
- Implement `apps/api` as a **modular monolith** in Java Spring Boot (Maven) with explicit domain packages (`auth`, `user`, `location`, `property`, `listing`, `search`, `recommendation`, `favorite`, `inquiry`, `notification`, `moderation`, `ingestion`, `audit`).
- Keep `apps/ai-service` in Python FastAPI so it can use Python AI SDKs cleanly, communicating with `apps/api` via authenticated internal REST endpoints or validated MongoDB read models.

## Consequences

- Single deployable core API reduces operational overhead while preserving clean module boundaries for future extraction.
- Domain logic stays in service classes; controllers only handle HTTP/DTO mapping and validation.
