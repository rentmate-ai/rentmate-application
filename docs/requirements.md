# RentMate AI — Requirements & India Launch Market Assumptions

## 1. Launch Market Profile: India (`IN`)

While the architecture is global-ready (explicit ISO country/currency/locale/timezone on all entities), **Milestone 1–6 launch targets India across all cities, towns, and localities**:

- **Country:** `IN` (ISO 3166-1 alpha-2)
- **Primary Currency:** `INR` (ISO 4217), stored in integer minor units (paise: `1 INR = 100 minor units`)
- **Primary Locale & Timezone:** `en-IN`, `Asia/Kolkata` (all timestamps stored in UTC in MongoDB)
- **Geographic Coverage:** All Indian states, Union Territories, Tier-1/2/3 cities, localities, and PIN codes — without hardcoding a closed static list of cities.
- **Regional Attributes (Optional in global schema, supported in India UI/search):**
  - `bhk`: `1RK`, `1BHK`, `2BHK`, `3BHK`, `4BHK+`
  - `brokerage`: `NO_BROKERAGE`, `FIXED`, `PERCENTAGE`, `DAYS_OF_RENT`
  - `depositMonths` / `depositMinor`
  - `preferredTenantType`: only lawful, policy-approved options (e.g., `FAMILY`, `BACHELORS`, `ANY`) subject to anti-discrimination policy review.

## 2. Listing Categories

Common discriminator `listingType`:
- `ENTIRE_PROPERTY` — full flat, house, villa, studio
- `PRIVATE_ROOM` — private room in a shared flat/PG/standalone unit
- `SHARED_ROOM` — bed/space in a shared room
- `REPLACEMENT` — existing tenant seeking a replacement for their room/bed
- `ROOMMATE_WANTED` — existing household seeking a flatmate

## 3. All-India Fuzzy Location Search Requirements

Users in India frequently search using abbreviations, alternate spellings, phonetic variants, landmarks, or PIN codes (e.g., `Bengaluru` vs `Bangalore`, `Gurugram` vs `Gurgaon`, `Hyd` / `Hitech City` / `Madhapur`, `500081`).

Required 4-layer strategy:
1. **MongoDB Atlas Search (`autocomplete` + `fuzzy`)** across `cities` and `localities` with alias/synonym support (`maxEdits: 2`, `prefixLength: 1`).
2. **Geocoding Provider Fallback (India-scoped):** When a query is not yet in the `cities`/`localities` cache (e.g., a smaller town, new layout, or PIN code), resolve via the `GeocodingProvider` interface (`country=IN`), cache normalized place metadata according to provider terms, and convert to GeoJSON `[lng, lat]`.
3. **Geospatial Radius & Viewport Search (`2dsphere`):** Query `properties.location` using `$geoNear` / `$geoWithin` so nearby localities are surfaced transparently with distance.
4. **LLM Query Normalization (AI Search only):** Normalize informal Hinglish/English queries into structured location text, then invoke deterministic location suggestion & search tools. Never fabricate coordinates or locations.

## 4. Non-Negotiable Product Guardrails

- **Truthful inventory:** Every displayed listing must map to a real MongoDB document in `listings`.
- **Hard filters first:** Budget, currency, city/radius, listing type, and availability are evaluated deterministically in MongoDB before semantic/AI ranking.
- **Privacy:** Private street addresses, owner phone/email, and internal tokens are never returned in public search results.
- **Legal aggregation:** No unauthorized scraping of login-gated sites or platforms that forbid automated collection.
