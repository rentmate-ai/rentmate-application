# India (`IN`) Launch Readiness & Market Enablement Checklist

## Market Configuration
- **Country Code:** `IN`
- **Currency:** `INR` (minor units = paise)
- **Locale & Timezone:** `en-IN`, `Asia/Kolkata` (UTC stored in MongoDB)
- **Geographic Scope:** All Indian cities, towns, PIN codes, and localities via Atlas Search + deterministic fuzzy/alias matcher + Google/Nominatim geocoding fallback.

## Pre-Launch Verification Checklist
- [x] Argon2id password hashing, JWT access tokens, rotating SHA-256 refresh sessions.
- [x] Private street addresses AES-256-GCM encrypted at rest and stripped from public API responses.
- [x] Rate limiting (`RateLimitFilter`) on auth, inquiries, and reports + CSP/frame security headers.
- [x] Explicit currency enforcement on rent range filters and dated FX metadata for cross-currency conversion.
- [x] External aggregators disabled by default (`enabled: false`), SSRF guard on feed URLs, layered deduplication, and `lastSeenAt` + original URL attribution.
- [x] Deduplicated saved-search alerts (`deduplicationKey`) and explicit notification channel preferences.
- [x] User data export (`GET /api/v1/users/me/export`) and account deletion/anonymization (`DELETE /api/v1/users/me`).
- [ ] Apply [atlas-search-indexes.json](../../infra/mongodb/atlas-search-indexes.json) and [atlas-vector-index.json](../../infra/mongodb/atlas-vector-index.json) in MongoDB Atlas Search UI for production scale.
- [ ] Legal review sign-off for Privacy Policy, Terms of Service, and Indian housing/DPDP compliance before opening public production traffic.
- [ ] Production secrets set in secret manager (`JWT_ACCESS_SECRET`, `FIELD_ENCRYPTION_KEY_B64`, `INTERNAL_SERVICE_TOKEN`, `S3_*`, `SMTP_*`).
