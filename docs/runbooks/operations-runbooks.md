# RentMate AI — Operational Runbooks

## 1. MongoDB Atlas Restore & Point-in-Time Recovery
1. Open MongoDB Atlas → Cluster → **Backup & Restore**.
2. Select target snapshot or point-in-time timestamp prior to incident.
3. Restore to a staging/verification cluster first; verify `mongockChangeLog`, `listings`, `users`, and `external_records` counts.
4. Rotate credentials and update `MONGODB_URI` in secret manager before promoting.

## 2. Queue Backlog & Poison Messages (RabbitMQ)
1. Inspect RabbitMQ Management UI (`:15672` locally) for queue depth and unacked consumers.
2. Inspect dead-letter queues; capture sample message IDs without logging PII.
3. Scale worker instances horizontally (`worker` replicas) or fix schema poison payload before re-queueing.

## 3. Source Provider Token Expiry / Quota Exhaustion / Terms Change
1. Disable the affected connector immediately via `PATCH /api/v1/admin/sources/{id}` (`{ "enabled": false }`) or `/admin/sources`.
2. Rotate credentials in the external secret manager (update `secretReference` pointer if changed).
3. If a provider terminates access or changes terms, keep `enabled: false` and run source-retention cleanup on `external_records` & linked `listings`.

## 4. LLM Provider Outage or Cost Spike
1. `apps/ai-service` automatically falls back to `deterministic-fallback` filter extraction and grounded template replies on provider timeouts/errors.
2. To force deterministic fallback immediately without code deploy, remove/disable `LLM_API_KEY` or set `LLM_PROVIDER=disabled` and restart `ai-service`.
3. Verify `/api/v1/ai/search/preview` continues returning grounded results and `/search` remains fully operational.

## 5. Accidental Listing Publication & Image Takedown
1. Reject or remove listing immediately via `POST /api/v1/admin/listings/{id}/reject` or `DELETE /api/v1/listings/{id}`.
2. Delete offending S3/MinIO object key (`listings/{id}/{imageId}.*`) and invalidate CDN cache path.
3. Confirm removal in `audit_events`.

## 6. Personal-Data Incident & Account Compromise
1. Revoke all active sessions for affected user(s) via `/api/v1/auth/logout-all` or mark `users.status = SUSPENDED`.
2. Rotate `JWT_ACCESS_SECRET` if token-signing compromise is suspected (invalidates all active access tokens).
3. Rotate `FIELD_ENCRYPTION_KEY_B64` with re-encryption plan if address-key exposure is suspected.
4. Notify affected users and legal counsel per applicable jurisdiction timelines.
