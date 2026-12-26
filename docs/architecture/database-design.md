# MongoDB Database Design (`rentmate`)

## Design Principles

1. **MongoDB Atlas** is the single primary operational, geospatial, full-text/fuzzy, and vector database.
2. **String UUIDs (`_id`)** or BSON `ObjectId` — use **UUIDv4/v7 strings (`_id`)** consistently across Java (`apps/api`) and Python (`apps/ai-service`) for clean OpenAPI traceability.
3. **UTC Timestamps:** All `createdAt`, `updatedAt`, `publishedAt`, `lastSeenAt`, `expiresAt` fields stored as BSON `Date` in UTC.
4. **Money Representation:** Integer minor units (`rentMinor`, `depositMinor`) + explicit ISO 4217 `currency` (`INR` default). Never use floating point for money.
5. **GeoJSON Standard:** All coordinates stored as GeoJSON `{ "type": "Point", "coordinates": [longitude, latitude] }` with `2dsphere` indexes.
6. **Public vs. Private Separation:** Private residential addresses (`privateAddressEncrypted`) and raw contact details are isolated from public search projections.
7. **Schema & Index Versioning:** Managed by **Mongock** (`apps/api/.../migration`) plus Atlas Search / Vector Search JSON index definitions stored in version control.

---

## Core Collections

### 1. Identity & Preferences
- **`users`**: `_id`, `email` (unique sparse), `phoneE164` (unique sparse), `passwordHash` (Argon2id), `displayName`, `avatarObjectKey`, `status`, `roles[]` (`SEEKER`, `OWNER`, `TENANT`, `BROKER`, `ADMIN`, `DATA_OPS`), `preferredLocale`, `countryCode`, `timezone`, `emailVerifiedAt`, `phoneVerifiedAt`, `lastLoginAt`, `createdAt`, `updatedAt`, `deletedAt`.
- **`user_preferences`**: `_id` (`userId`), `preferredCurrency`, `preferredLocale`, `preferredTimezone`, `budgetMinMinor`, `budgetMaxMinor`, `budgetCurrency`, `preferredListingTypes[]`, `preferredOccupancy[]`, `preferredLocations[]`, `preferredAmenities[]`, `availableFrom`, `explicitPreferences`, `inferredPreferences`, `updatedAt`.
- **`oauth_accounts`**: `_id`, `userId`, `provider`, `providerSubject`, `createdAt`. Unique `(provider, providerSubject)`.
- **`refresh_sessions`**: `_id`, `userId`, `tokenHash`, `expiresAt` (TTL index), `revokedAt`, `deviceLabel`, `createdAt`.

### 2. Location Hierarchy (All-India + Global)
- **`countries`**: `_id` (`IN`, etc.), `name`, `defaultCurrency`, `defaultLocale`, `defaultTimezone`.
- **`administrative_areas`**: `_id`, `countryCode`, `name`, `normalizedName`, `level` (`STATE`, `UT`), `providerPlaceId`.
- **`cities`**: `_id`, `countryCode`, `administrativeAreaId`, `name`, `normalizedName`, `aliases[]` (e.g., `["Bangalore", "BLR"]`), `center` (GeoJSON Point), `providerPlaceId`.
- **`localities`**: `_id`, `countryCode`, `cityId`, `cityName`, `name`, `normalizedName`, `aliases[]`, `postalCodes[]`, `center` (GeoJSON Point), `boundary` (GeoJSON Polygon, optional), `providerPlaceId`.

### 3. Properties & Listings
- **`properties`**: `_id`, `createdBy`, `countryCode`, `administrativeAreaId`, `cityId`, `localityId`, `locationSummary` (`city`, `locality`, `state`, `postalCode`), `propertyType`, `bedroomCount`, `bathroomCount`, `areaValue`, `areaUnit`, `furnishing`, `location` (GeoJSON Point, `2dsphere`), `publicAddress`, `privateAddressEncrypted`, `buildingName`, `createdAt`, `updatedAt`.
- **`listings`**:
  - `_id`, `propertyId`, `ownerUserId`
  - `listingType` (`ENTIRE_PROPERTY`, `PRIVATE_ROOM`, `SHARED_ROOM`, `REPLACEMENT`, `ROOMMATE_WANTED`)
  - `title`, `description`, `status` (`DRAFT`, `PENDING_REVIEW`, `ACTIVE`, `PAUSED`, `RENTED`, `EXPIRED`, `REJECTED`, `REMOVED`)
  - `sourceType` (`USER_POSTED`, `PARTNER_FEED`, `PUBLIC_FEED`, `USER_SUBMITTED_LINK`)
  - `rentMinor`, `currency`, `billingPeriod`, `depositMinor`, `depositCurrency`, `brokerageType`, `brokerageAmountMinor`
  - `availableFrom`, `leaseMinMonths`, `leaseMaxMonths`, `occupancyType`, `availableBeds`, `roomCount`
  - `furnishing`, `petPolicy`, `houseRules[]`, `amenities[]` (normalized codes), `regionalAttributes` (e.g., `bhk`), `contactVisibility`
  - Embedded `locationSnapshot`: `{ countryCode, cityId, cityName, localityId, localityName, coordinates: GeoJSON Point }` (denormalized for single-collection fast search + `2dsphere` query without `$lookup`!)
  - Embedded `images[]`: `[{ id, objectKey, thumbnailKey, contentType, width, height, position, moderationStatus }]`
  - `publishedAt`, `expiresAt`, `lastConfirmedAt`, `lastSeenAt`, `moderationStatus`, `createdAt`, `updatedAt`, `deletedAt`
- **`listing_status_history`**: `_id`, `listingId`, `oldStatus`, `newStatus`, `changedBy`, `reason`, `createdAt`.

### 4. External Ingestion & Provenance
- **`source_providers`**: `_id`, `providerCode` (unique), `displayName`, `providerType`, `termsUrl`, `enabled`, `minimumIntervalSeconds`, `rateLimitConfig`, `retentionPolicy`, `createdAt`, `updatedAt`.
- **`source_connections`**: `_id`, `providerId`, `accountReference`, `secretReference` (pointer only), `status`, `lastSuccessAt`, `lastErrorAt`, `lastErrorCode`, `createdAt`, `updatedAt`.
- **`external_records`**: `_id`, `providerId`, `externalRecordId`, `canonicalSourceUrl`, `listingId`, `rawPayloadObjectKey`, `payloadHash`, `extractionStatus`, `extractionConfidence`, `firstSeenAt`, `lastSeenAt`, `sourcePublishedAt`, `sourceUpdatedAt`, `sourceDeletedAt`, `attribution`, `fingerprints[]`.
- **`ingestion_runs`**: `_id`, `providerId`, `startedAt`, `finishedAt`, `status`, `recordsFetched`, `recordsCreated`, `recordsUpdated`, `recordsSkipped`, `recordsFailed`, `rateLimitCount`, `errorSummary`.

### 5. Engagement, AI & Operations
- **`favorites`**: `_id`, `userId`, `listingId`, `createdAt`. Unique `(userId, listingId)`.
- **`saved_searches`**: `_id`, `userId`, `name`, `filters`, `notificationEnabled`, `lastMatchedAt`, `createdAt`, `updatedAt`.
- **`listing_interactions`**: `_id`, `userId`, `anonymousSessionId`, `listingId`, `interactionType`, `metadata`, `createdAt` (TTL index for raw event retention).
- **`listing_embeddings`**: `_id` (`listingId`), `status`, `countryCode`, `cityId`, `listingType`, `currency`, `rentMinor`, `embedding[]` (vector), `embeddingModel`, `contentHash`, `updatedAt`.
- **`conversations`**: `_id`, `userId`, `title`, `status`, `locale`, `searchState` (`normalizedFilters`, `missingFields`, `lastResultListingIds`), `createdAt`, `updatedAt`.
- **`conversation_messages`**: `_id`, `conversationId`, `role`, `content`, `toolName`, `toolArguments`, `toolResultSummary`, `tokenUsage`, `createdAt`.
- **`notifications`**: `_id`, `userId`, `notificationType`, `channel`, `payload`, `status`, `deduplicationKey` (unique sparse), `scheduledAt`, `sentAt`, `createdAt`.
- **`reports`**: `_id`, `reporterUserId`, `listingId`, `reportedUserId`, `reason`, `description`, `status`, `createdAt`, `resolvedAt`.
- **`audit_events`**: `_id`, `actorUserId`, `action`, `resourceType`, `resourceId`, `metadata`, `createdAt`.
- **`outbox_events`**: `_id`, `eventType`, `aggregateType`, `aggregateId`, `payload`, `status`, `attempts`, `createdAt`, `processedAt`.

---

## MongoDB Atlas Search & Vector Search Indexes

### Atlas Search Index: `location_fuzzy_idx` (on `cities` and `localities`)
Supports typo-tolerant autocomplete for all Indian cities/localities and alternate spellings (`aliases`):
```json
{
  "mappings": {
    "dynamic": false,
    "fields": {
      "countryCode": { "type": "token" },
      "name": [
        { "type": "string", "analyzer": "lucene.standard" },
        { "type": "autocomplete", "tokenization": "edgeGram", "minGrams": 2, "maxGrams": 15 }
      ],
      "aliases": [
        { "type": "string", "analyzer": "lucene.standard" },
        { "type": "autocomplete", "tokenization": "edgeGram", "minGrams": 2, "maxGrams": 15 }
      ],
      "postalCodes": { "type": "token" }
    }
  }
}
```

### Atlas Search Index: `listings_search_idx` (on `listings`)
Supports full-text + fuzzy location + exact facet pre-filtering (`status`, `currency`, `rentMinor`, `listingType`, `locationSnapshot.coordinates`).

### Atlas Vector Search Index: `listing_embeddings_vec_idx` (on `listing_embeddings`)
Cosine similarity index on `embedding` with pre-filter fields (`status`, `countryCode`, `cityId`, `listingType`, `currency`, `rentMinor`).
