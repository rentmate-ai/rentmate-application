# ADR 0001: Use MongoDB Atlas as Primary Database

- **Status:** Accepted
- **Date:** 2026-12-13

## Context

The initial architecture draft proposed PostgreSQL + PostGIS + pgvector. The project owner selected **MongoDB Atlas** as the primary database.

## Decision

Use **MongoDB Atlas** as the primary operational, geospatial, full-text/fuzzy search, and vector search database:
- **Document model** fits heterogeneous regional property attributes (`regionalAttributes`), multi-source external payloads/provenance (`external_records`), and embedded `locationSnapshot` + `images` on `listings` to eliminate expensive multi-table joins on search reads.
- **`2dsphere` GeoJSON indexes** replace PostGIS for point-radius and viewport map queries.
- **Atlas Search** (`autocomplete` + `fuzzy` + `synonyms`) replaces PostgreSQL FTS/trigram search for typo-tolerant Indian city and locality search.
- **Atlas Vector Search** replaces `pgvector` for semantic description matching.
- **Mongock** manages versioned schema/index migrations and seed data in `apps/api`.
- **Replica Set multi-document transactions** (native in Atlas) + an `outbox_events` collection provide reliable domain event publishing.

## Consequences

- Requires MongoDB Atlas (or `mongodb-atlas-local` in Docker) to test Atlas Search and Vector Search indexes; standard unit/integration queries also work against a standard MongoDB replica set, with deterministic regex/text fallback when Atlas Search is disabled in offline tests.
- All monetary values must still use integer minor units (`Long`) + explicit currency code (`INR`, etc.); never floating-point.
