# ADR 0002: All-India Fuzzy & Geospatial Location Search Strategy

- **Status:** Accepted
- **Date:** 2026-12-13

## Context

RentMate AI is launching across **all cities, towns, and localities in India**. Users frequently type spelling variations (`Bangalore`/`Bengaluru`, `Gurgaon`/`Gurugram`, `Vizag`/`Visakhapatnam`), typos (`Gachibowli` -> `Gachiboli`), locality names without city names (`Koramangala`), or PIN codes (`560034`). Relying purely on exact string equality fails, while relying purely on an LLM to guess locations risks hallucinated coordinates.

## Decision

Adopt a 4-stage hybrid location resolution pipeline:
1. **MongoDB Atlas Search (`autocomplete` + `fuzzy`):** Fast typo-tolerant prefix and fuzzy matching (`maxEdits: 2`) over `cities` and `localities` collections (including `aliases[]` and `postalCodes[]`).
2. **Provider-Abstracted Geocoding Fallback:** If a query has no local match (e.g., smaller town or street landmark), call a configured `GeocodingProvider` (`google` / `mapbox` / `nominatim`) scoped to `country=IN` and cache canonical place metadata in MongoDB/Redis per provider terms.
3. **`2dsphere` Geo Radius Search:** Convert resolved locations to `[longitude, latitude]` and evaluate `$geoNear` / `$geoWithin` on `listings.locationSnapshot.coordinates` so nearby properties match even when locality naming differs.
4. **LLM Pre-Normalization (Conversational Search Only):** The AI assistant extracts and cleans location mentions from natural language (e.g., Hinglish) and passes them to the deterministic `get_location_suggestions` tool.

## Consequences

- Works across every city and town in India without requiring a pre-seeded database of every micro-locality.
- Hard geographic bounds remain deterministic and auditable.
