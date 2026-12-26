# RentMate AI

Global-ready rental discovery marketplace with controlled external aggregation and a tool-using AI search assistant — launching first across **India (all cities, INR)** and backed by **MongoDB Atlas**.

## Architecture at a Glance

- **`apps/web`** — Next.js (App Router), React, TypeScript, Tailwind CSS
- **`apps/api`** — Java (Spring Boot, Maven), REST `/api/v1`, OpenAPI, MongoDB Atlas + Mongock migrations
- **`apps/ai-service`** — Python (FastAPI), structured filter extraction, grounded tool-calling search assistant
- **Infrastructure** — MongoDB Atlas (`2dsphere` geo, Atlas Search fuzzy location search, Atlas Vector Search), Redis, RabbitMQ, S3-compatible storage (MinIO locally), Mailpit (local email)

## Prerequisites

- Docker Desktop (for Redis, RabbitMQ, MinIO, Mailpit)
- MongoDB Atlas URI (or local MongoDB replica set)
- Java JDK 19/21+ & Apache Maven 3.9+
- Node.js 20+ & npm
- Python 3.11+

## Quick Start (Local Development)

1. Copy environment variables and add your MongoDB Atlas URI and provider keys:
   ```bash
   cp .env.example .env
   ```
2. Start local supporting services (Redis, RabbitMQ, MinIO, Mailpit):
   ```bash
   docker compose up -d redis rabbitmq minio minio-init mailpit
   ```
3. Run the Spring Boot API (`apps/api`):
   ```bash
   cd apps/api
   mvn spring-boot:run
   ```
4. Run the FastAPI AI service (`apps/ai-service`):
   ```bash
   cd apps/ai-service
   python -m venv .venv
   # Activate venv, install requirements, and run:
   pip install -r requirements.txt
   uvicorn app.main:app --reload --port 8000
   ```
5. Run the Next.js web app (`apps/web`):
   ```bash
   cd apps/web
   npm install
   npm run dev
   ```

## Documentation

- [Implementation Status](docs/implementation-status.md)
- [Requirements & India Launch Scope](docs/requirements.md)
- [System Overview](docs/architecture/system-overview.md)
- [MongoDB Database Design](docs/architecture/database-design.md)
- [Architecture Decision Records](docs/adr/)
- [Threat Model](docs/security/threat-model.md)
- [AI Agent Tool Contracts](docs/ai/agent-tool-contracts.md)
- [Source Approval Checklist](docs/ingestion/source-approval-checklist.md)
- [OpenAPI Conventions](docs/api/openapi-conventions.md)
