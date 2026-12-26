# AI Agent Tool Contracts

The AI orchestration service (`apps/ai-service`) operates strictly through typed, validated, server-authorized backend tools. The LLM never queries MongoDB directly for writes or arbitrary reads.

## Approved Tools

1. **`search_listings(filters, cursor, limit)`**
   - `filters`: `countryCode` (default `IN`), `city`, `localities[]`, `coordinates`, `radiusKm`, `listingTypes[]`, `currency` (default `INR`), `minRentMinor`, `maxRentMinor`, `availableFrom`, `occupancy[]`, `furnishing[]`, `amenities[]`, `brokerage`, `sort`.
   - `limit`: capped at `20` per call.
   - Returns only `ACTIVE` listings with public fields.
2. **`get_location_suggestions(query, country_code)`**
   - Uses fuzzy Atlas Search + Geocoding fallback to resolve ambiguous Indian cities, localities, or PIN codes before running `search_listings`.
3. **`get_listing_details(listing_id)`**
   - Returns public detail view of an authorized listing; never exposes `privateAddressEncrypted`.
4. **`get_similar_listings(listing_id, filters)`**
   - Returns nearby/similar active listings using deterministic filters + Atlas Vector Search similarity.
5. **`get_user_preferences()`** / **`propose_preference_update(preferences)`**
   - Reads explicit preferences; `propose_preference_update` returns a proposed diff requiring explicit user confirmation before persistence.
6. **`compare_listings(listing_ids)`**
   - Bounded to max 4 listing IDs; compares factual fields only.
7. **`save_listing(listing_id)`** / **`create_saved_search(filters, name)`** / **`create_alert(filters, channel)`**
   - Authenticated users only; `create_saved_search` and `create_alert` require explicit user confirmation.
8. **`explain_listing_match(listing_id, user_preferences)`**
   - Grounds explanation strictly in non-null matched database fields.
9. **`get_replacement_matches(listing_id_or_filters)`**
   - Matches practical room/property & household rules without using protected/sensitive attributes.
