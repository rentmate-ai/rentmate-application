# Security & Privacy Threat Model

## Key Assets to Protect
- User credentials (Argon2id password hashes, refresh token hashes, OAuth links).
- Private residential addresses (`privateAddressEncrypted`) and owner contact details.
- Uploaded images (EXIF GPS stripping, malware/MIME validation).
- AI conversation history and user preferences.
- External source credentials (`source_connections.secretReference`) and internal service tokens.

## Primary Threats & Mitigations

| Threat | Mitigation |
| :--- | :--- |
| **IDOR / Broken Object Level Auth** | Enforce `ownerUserId == currentUserId` or admin role server-side on all listing, favorite, saved-search, and conversation endpoints. |
| **Private Address / PII Leakage** | Separate `privateAddressEncrypted` from public `listings` projection; reveal contact details only after policy checks and user action. |
| **NoSQL Injection** | Use Spring Data MongoDB typed criteria/repositories and strict DTO validation; never pass raw user JSON into `$where` or unvalidated MongoDB query maps. |
| **Prompt Injection (AI)** | Treat all listing descriptions, external feeds, and user text as untrusted data; enforce strict Pydantic/JSON schemas on tool inputs; never allow LLM to execute raw DB queries. |
| **SSRF (Image/Link Import)** | Allowlist schemes (`https`), block RFC1918/link-local/loopback IPs, enforce response size and timeout limits. |
| **EXIF GPS Leakage in Photos** | Re-encode/strip EXIF metadata on image ingestion before serving public CDN URLs. |
| **Credential / Brute Force Abuse** | Rate limit signup, login, OTP, password reset, and contact reveal via Redis. |
| **Secret Exposure** | Store all secrets in environment/secret manager; redact tokens and PII from logs and `audit_events`. |
