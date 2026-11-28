# Security Remediation — Batch 2: Webhook Event Ordering (F-002, F-003, F-004, F-006)

Date: 2026-11-28 · Branch: `legacy-reel-increment-recovery` · Nothing committed or pushed.

Scope: `worker/src/index.js` and `worker/test_runner.mjs` only.
`PRODUCTION_READINESS_AUDIT.md` and the Android app are unchanged.
Batch 1 (F-007, F-009) is recorded separately in `SECURITY_REMEDIATION_BATCH1_F007_F009.md`.

## Status

| Finding | Status |
|---|---|
| F-002: revocation webhooks discarded as stale | **Fixed.** Also fixed a related attribution gap for refunds (below). |
| F-003: renewal `charged` dropped after `ensure-subscription` marks EXPIRED | **Fixed** |
| F-004: promo ₹29 cycle rejected when `/verify` wins the race | **Fixed.** Cycle number now comes from Razorpay `paid_count`; mismatches produce a structured anomaly log. |
| F-006: server reconciles (ensure, restore, cancel) return success without writing | **Fixed** |

All four were **reproduced** by the new tests against the pre-fix code before being fixed (details below).

---

## Root causes

### F-002 / F-003 — wrong event time, wrong comparison
`extractAuthoritativeEventTimeMs` took the event time from entity timestamps, in this order:
1. `updated_at`
2. `created_at`
3. `current_start`
4. the subscription's `created_at`
5. the payment's `created_at`

The webhook envelope's own `created_at` came last.

Razorpay entities have no `updated_at`. So for a halt, cancellation, refund, dispute or renewal, the "event time" was really the subscription's *creation* time, which is weeks or months old.

`isEventStale` then compared that time against:
- `lastEventTimestamp`, and
- the server-written `updatedAt` (or Firestore `updateTime`).

Every revocation and every renewal after any server write therefore looked stale. The handler acknowledged them with HTTP 200, marked them COMPLETED, and changed nothing.

Dispute events used `dispute.created_at`, so every event after the first for the same dispute had an *equal* time and was dropped.

### F-006 — server reconciles failed closed
`/api/ensure-subscription`, `/api/restore-subscription`, `/api/cancel-subscription` and `/api/verify-subscription` call the reconcile functions with no webhook envelope.

- **Restore's pending, completed, cancelled and halted branches:** `isEventStale(existing, null)` returned `true` (fail closed). Nothing was written.
- **Ensure, restore-active and verify:** these pass the fetched Razorpay entity, so the time became its creation time. That is older than `updatedAt`, so the call was "stale" and nothing was written.
- **Cancel:** it passed a synthetic envelope, but the subscription entity's `created_at` still won.

In every case the reconcile function returned `success: true` ("Ignored stale…"). The endpoints reported `restored: true`, `ACTIVE` or `cancelAtPeriodEnd: true` while Firestore was unchanged.

### F-004 — off-by-one in the promo cycle count
The promo monthly amount was checked with `renewalCount < 3 ? ₹19 : ₹29`.

`renewalCount` was incremented locally on each non-intro `subscription.charged`. When `/verify-subscription` won the activation race, it set `renewalCount = 0`, and the cycle-1 `charged` webhook was then dropped as stale (F-002). So the counter ran one behind. On cycle 4 the counter read 2, ₹19 was expected, and the real ₹29 charge was ignored as `ignored_amount_mismatch`.

### Related gap found while testing F-002 (refund attribution)
A refund is only applied if a subscription ID can be resolved for it. That ID came only from a subscription entity or `payment.subscription_id`.

A real `refund.processed` envelope contains only `refund` and `payment`. I could not confirm that Razorpay subscription payment entities carry `subscription_id`.

The fallback map (`payment_events/{paymentId}`) was readable through `lookupPaymentDetails`, but `recordPaymentUidMap` was **defined and never called**. Refunds also didn't use the fallback at all, only disputes did. Existing refund tests put `subscription_id` on the payment entity, which hid this.

---

## Controls implemented (`worker/src/index.js`)

1. **Event time = webhook envelope `created_at`** (`extractAuthoritativeEventTimeMs`).
   - If the envelope time is missing, it falls back to the triggering payment's or refund's `created_at`, never to subscription or dispute creation times or `current_start`.
   - Entity `updated_at` is ignored.
   - With no envelope, it returns `null`.
   - The existing checks still apply: positive, finite, seconds→ms, and at most 5 minutes in the future.
2. **Staleness compares only against `lastEventTimestamp`** (`isEventStale`). `updatedAt` and `updateTime` are never consulted.
   - Activation and charge events need a strictly newer time; an equal time is a duplicate, which preserves the previous contract.
   - Revocation handlers pass `allowEqual`: pending, halted, cancelled, completed, refund and dispute. A revocation in the same second as the last applied event is applied, not dropped.
   - A webhook with no verifiable time still fails closed.
3. **Server-authoritative reconciles use the fetch time** (`isServerAuthoritativeReconcile`, `getServerFetchEventTimeMs`, `applyEventOrderingFields`).
   - A reconcile with no webhook envelope uses `Date.now()` as its event time. That is when the Worker read the state from Razorpay.
   - It is ordered like any event, persisted, and records `lastEventTimestamp` plus `lastServerReconcileAt`.
   - Why fetch time rather than skipping ordering: Razorpay retries webhooks for hours. Skipping ordering would let a retried *old* `subscription.activated` resurrect a subscription that restore had just recorded as halted. With fetch time, the fetched state already includes every event created before the fetch, so those retries are correctly treated as stale. This is tested.
4. **No `success: true` without persistence:**
   - `/api/cancel-subscription` now reconciles the Razorpay cancel response in server-authoritative mode, with no synthetic envelope. Both of its paths, including "already cancelled", return **503** if the reconcile did not complete.
   - `/api/restore-subscription` returns **503** if the pending, completed, cancelled or halted reconcile fails. The active branch already checked its result.
   - Writes go through `updateFirestoreSubscription`, which throws on failure.
5. **Promo amount uses Razorpay `paid_count`** (`getAuthoritativePaidCount`, `resolvePromoMonthlyExpectedAmount`).
   - Paid cycles 1–3 are ₹19 and cycles 4 and later are ₹29, based on the subscription entity's `paid_count`.
   - This applies to both the webhook and `/verify-subscription`.
   - When the entity has `paid_count`, `renewalCount` is set from it instead of being incremented locally, so verify plus webhook can no longer drift.
   - Without `paid_count`, it falls back to the stored count and doesn't double-count a payment that is already `latestPaymentId`.
   - `paid_count` is now passed through from the webhook (activated, charged and authenticated-intro) and from verify.
6. **Structured anomaly logs** (`logBillingAnomaly`): one JSON line per event with `type: "billing_anomaly"` and a `kind`:
   - `stale_event_ignored` (every handler)
   - `amount_mismatch` (webhook and verify), including expected and received amounts, cycle number, source and `paid_count`
   - `foreign_subscription_event_ignored`
   - `payment_map_write_failed`

   No Firebase UID is included; this is tested. Workers Logs or Logpush can alert on `type == "billing_anomaly"`.
7. **Foreign-subscription guard** (`isForeignSubscriptionEvent`). Pending, halted, cancelled and completed events for a subscription other than the user's current `subscriptionId` are ignored.
   - Before this batch these handlers were accidentally no-ops, so a late halt for an old, replaced subscription could not revoke the new one. Fixing F-002 would have exposed that.
   - Refund and dispute already had equivalent checks.
8. **Refund and dispute attribution:**
   - Reconciled activations and charges now record `payment_events/{paymentId}` (owner and subscription). This is non-fatal and logged on failure.
   - Refund events now resolve the subscription from that map when the envelope has no subscription entity, matching what disputes already did.
9. **Exports for unit tests:** `extractAuthoritativeEventTimeMs`, `isEventStale` and `resolvePromoMonthlyExpectedAmount`.

The diff against the pre-batch file is about 320 lines added and 123 removed or changed in `index.js`.

---

## Tests (`worker/test_runner.mjs`)

### New regression tests
These are 15 tests (`B2-*`). The fixtures use realistic Razorpay envelopes:
- The envelope has `entity: "event"`, `account_id`, `contains`, `payload` and a top-level `created_at`.
- Subscription entities include `paid_count`, `remaining_count`, `offer_id`, `charge_at`, etc.
- Payment entities include `invoice_id`, have `notes: []`, and have **no `subscription_id`**.
- Refund and dispute entities are realistic.
- **No `updated_at` is invented on any entity.**
- Each webhook uses its own source IP, because the endpoint is rate-limited to 120 per minute per IP.

| Test | Scenario | Fails before fix? |
|---|---|---|
| B2-F002-01 | `refund.processed` (refund+payment only) after activation revokes | Yes: stayed ACTIVE |
| B2-F002-02 | `subscription.halted` after activation revokes | Yes: stayed ACTIVE |
| B2-F002-03 | `subscription.cancelled` (immediate) revokes | Yes: stayed ACTIVE |
| B2-F002-04 | dispute created (hold), then lost (same `dispute.created_at`), revokes | Yes: no hold |
| B2-F002-05 | `subscription.pending` and `subscription.completed` applied | Yes: stayed ACTIVE |
| B2-F002-06 | An older halt cannot override a newer activation (ordering kept) | No: guard against over-correction |
| B2-F002-07 | A halt for an old subscription does not revoke the current one | No: guard for new behaviour |
| B2-F003-01 | ensure marks EXPIRED at the boundary, then renewal `charged` restores ACTIVE | Yes: stayed EXPIRED |
| B2-F004-01 | `/verify` wins the race, cycles 2–3 at ₹19, cycle 4 at ₹29 accepted, `renewalCount` = 4 | Yes: cycle 4 rejected |
| B2-F004-02 | Helper per `paid_count`; a wrong amount is still rejected with a UID-free structured log | Yes\* |
| B2-F006-01 | restore persists a Razorpay halt, and a retried old activation cannot resurrect it | Yes: stayed ACTIVE |
| B2-F006-02 | restore after EXPIRED persists ACTIVE and the new period | Yes: `restored: true`, but Firestore EXPIRED |
| B2-F006-03 | cancel persists `cancelAtPeriodEnd` over prior webhook state | Yes: not persisted |
| B2-F006-04 | ensure persists a renewal found on Razorpay | Yes: old period kept |
| B2-UNIT-01 | Envelope time used; `updatedAt` ignored; equal-time rules | Yes |

\* In the pre-fix run, the new helper was stubbed to the old count-based logic so the file could import. B2-F004-02 fails there on the `paid_count` assertions. B2-F004-01 is the end-to-end reproduction that needs no stub.

### Existing tests updated (intentional contract changes)
- **Webhook Tests M, N, O:** these asserted that an event 9.999 s, 10 s or 10.001 s older than **`updatedAt`** is rejected, which is the F-002 bug itself. They now assert the same strict boundaries against **`lastEventTimestamp`**. The invented entity `updated_at` was removed from these three fixtures.
- **SEC-SUB-008:** this asserted that `isEventStale` honours Firestore `updateTime`, which is also the F-002 bug. It now asserts that an authoritative reconcile over a server-written document is persisted and records `lastServerReconcileAt` and `lastEventTimestamp`.
- No other existing test needed changes.

The audit noted that other older fixtures still carry invented `updated_at`. That field is now ignored, so those tests exercise the real precedence. I did not rewrite them in this batch.

### Commands and results
| Command | Result |
|---|---|
| Baseline before this batch (`cd worker; npm test`) | 492 passed, 0 failed |
| `cd worker; npm test` (after) | **507 passed, 0 failed** (492 + 15 new) |
| Same suite against pre-batch `index.js` (scratch copy) | 493 passed, 14 failed. The 13 bug-reproducing `B2-*` tests failed for the expected reasons, plus the updated SEC-SUB-008. B2-F002-06 and B2-F002-07 passed, as designed. |
| `node coupon_system.test.mjs` | 6 passed, 0 failed |
| `node --check src/index.js` | OK |
| `npx wrangler deploy --dry-run` (local bundle only, nothing deployed) | OK: 487.45 KiB, 74.99 KiB gzip |
| `npm run secret-scan` (repo root, from Batch 1) | OK: 344 files, 0 findings |

---

## Remaining risks and follow-ups
- **Razorpay payload assumptions are not confirmed against live Razorpay.** Nothing was sent to Razorpay or to staging. These assumptions need confirming with Razorpay test mode in staging:
  - The envelope `created_at` is the event time.
  - `paid_count` includes the charge that triggered `subscription.charged` / `subscription.activated`.
  - The ₹2 trial upfront payment is not counted in `paid_count`.

  Run a test-mode refund, halt, cancel and dispute, plus a promo subscription through cycle 4, and check Firestore after each.
- **Clock skew:** server reconciles use the Worker clock, while webhooks use Razorpay's clock. A webhook created within the skew window just *after* a server fetch could be ordered before it. NTP skew is milliseconds, so the window is small. Revocations use `allowEqual`, which helps at second granularity.
- **Existing payments have no payment map.** `payment_events` is written only from now on, so it is empty for charges made before deployment. A refund of an *older* payment whose envelope has no subscription entity or `payment.subscription_id` would still be unattributed. Consider a backfill from `subscription_map` / `latestPaymentId`, or fetching the invoice to get `subscription_id`.
- **Possible stale reply from server reconciles:** if a webhook created after the fetch is processed first, the server reconcile is correctly skipped as stale. Ensure or restore may then reply based on the fetched state, while Firestore holds the newer webhook state. The data is correct; the reply may lag by one event.
- **Not in this batch:** the audit's F-015 (no grace period), F-052 (offline lease revocation) and a scheduled reconcile sweep against Razorpay.
- **No monitoring is wired yet.** The anomaly log lines exist, but nothing alerts on them.
