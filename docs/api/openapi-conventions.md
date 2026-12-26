# OpenAPI & REST API Conventions

- **Base Path:** `/api/v1`
- **Contract Spec:** Auto-generated via `springdoc-openapi` at `/v3/api-docs` and `/swagger-ui.html` (disabled or auth-protected in production as configured).
- **Request Tracing:** Every request accepts or generates `X-Request-Id` (UUID) and returns it in the header and response metadata.
- **Pagination:** Cursor-based pagination (`cursor`, `limit`, `nextCursor`) for search feeds and large lists.
- **Timestamps:** ISO-8601 UTC (`2026-12-13T15:00:00Z`).
- **Money:** Integer minor units (`rentMinor`, `depositMinor`) paired with ISO 4217 currency (`currency: "INR"`).

## Standard Envelopes

**Success:**
```json
{
  "data": {},
  "meta": {
    "requestId": "uuid",
    "nextCursor": null
  }
}
```

**Error:**
```json
{
  "error": {
    "code": "VALIDATION_ERROR",
    "message": "One or more fields are invalid.",
    "fieldErrors": {
      "currency": "Unsupported currency code."
    },
    "requestId": "uuid"
  }
}
```
