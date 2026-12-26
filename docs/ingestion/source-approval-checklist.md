# External Source Onboarding & Approval Checklist

**Policy:** Every external connector is `enabled: false` by default until all items below are reviewed and signed off. Unauthorized scraping of login-gated sites, Facebook Marketplace/groups, or sites prohibiting automated collection is strictly forbidden.

## Source Approval Matrix (Template)

| Provider Code | Legal Entity | Integration Type | Permitted Fields | Image Rights (Copy vs Link) | Attribution Required | Max Polling Interval | Retention / Deletion Rule | Approved By & Date |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| *(none enabled yet)* | — | — | — | — | — | — | — | — |

## Mandatory Onboarding Checks

- [ ] Written contract, partner API approval, or explicit public feed license verified.
- [ ] Permitted display format confirmed (full text vs summary vs link-out only).
- [ ] Image rights verified (only copy to S3 if license permits; otherwise store permitted reference URL).
- [ ] Attribution text, logo, and canonical source URL requirements documented.
- [ ] Rate limits, quotas, and minimum polling interval configured in `source_providers`.
- [ ] Retention and source-deletion sync policy defined.
- [ ] Secrets stored in secret manager; only `secretReference` stored in `source_connections`.
- [ ] Sandbox/fixture integration tests pass (idempotency, retry backoff, circuit breaker).
