# Security Remediation — Batch 1 (F-007, F-009)

Date: 2026-11-28 · Branch: `legacy-reel-increment-recovery` · Nothing committed, pushed, rotated or rewritten.

`PRODUCTION_READINESS_AUDIT.md` is unchanged. This file records the remediation separately.

## Status summary

| Item | Status |
|---|---|
| F-007: exposed credential removed from tracked working-tree files | **Done** (12 occurrences in 6 files) |
| F-007: Razorpay key rotation/revocation | **PENDING — owner action required** |
| F-007: Git history cleanup | **PENDING — needs explicit approval** (plan below) |
| F-007: secret scanning | **Added** (`npm run secret-scan`) — passes |
| F-009: restore chunk path traversal / cross-user read | **Fixed**, with regression tests |

---

## F-007 — Exposed Razorpay test key secret

### Root cause
Security audit reports written in commit `7adbb46` quoted a hard-coded fallback secret verbatim (from a since-removed `functions/index.js`). They were committed and pushed. Only one of the copies was redacted later, in `439f623`.

### Findings (value never printed)
- **Tracked files (before fix):** 6 files, 12 occurrences. That matches the audit's list:
  `BACKEND_FIREBASE_SECURITY_AUDIT.md` (3), `SECURITY_RECONNAISSANCE.md` (1), `docs/BACKEND_FIREBASE_SECURITY_AUDIT.md` (3), `docs/FINAL_SECURITY_THREAT_MODEL_AND_REMEDIATION_ROADMAP.md` (1), `docs/FIREBASE_BACKEND_ATTACK_SURFACE_SECURITY_AUDIT.md` (3), `docs/SECURITY_RECONNAISSANCE.md` (1).
- **Untracked/ignored on disk:** the local `.env` (gitignored, never tracked) still holds the same value in `RAZORPAY_KEY_SECRET`. It was not modified. Update it after rotation.
- **Application/Worker config:** `worker/wrangler.jsonc` does not reference the value. The Worker reads `RAZORPAY_KEY_SECRET` only from a Cloudflare secret binding. No `functions/` directory or `worker/.dev.vars` exists. The Android app has no key secret. **The deployed Cloudflare secret value cannot be inspected from the repo.** If it is still the exposed test secret, it must be replaced as part of rotation.
- **History** (`git log --all -S`): introduced in **`7adbb46`** ("Save changes on audit branch", 2026-10-26). Still present in **`439f623`** (2026-11-04).
- **Refs that contain the value:** `origin/main`, `origin/audit-fixes`, `origin/varshith`, local `audit-fixes`, local `legacy-reel-increment-recovery`.
  Not in: local `main` (behind origin) or `payment-integration`.
- The exposed value is a `rzp_test` secret. No `rzp_live_` key, private key or service-account JSON was found in tracked files.

### Changes
- Each occurrence was replaced with the literal `[REDACTED_RAZORPAY_TEST_KEY_SECRET]`.
- Added `scripts/secret-scan.mjs`. It is a zero-dependency Node script that scans git-tracked files, or staged files with `--staged`. It never prints matched values. It has two layers:
  - **Pattern rules:** Razorpay live key IDs and secret assignments, PEM private keys, GCP service-account JSON, Google API keys and Cloudflare tokens.
  - **SHA-256 fingerprint denylist:** catches the specific leaked credential without storing it.
- Added root `package.json` scripts: `secret-scan` and `secret-scan:staged`.
- **Why a script instead of gitleaks/trufflehog:** the repo had no hooks, CI workflows or scanner config, and the brief said not to add a dependency without justification. The script is self-contained. gitleaks plus GitHub push protection are still recommended (below).

### Rotation steps (PENDING — must be done by the account owner)
1. Log in to the Razorpay Dashboard and switch to **Test Mode**. Go to **Account & Settings → API Keys**.
2. **Regenerate** the test key. This immediately invalidates the old key ID and secret pair. Download the new pair; it is shown once.
3. Store the new secret only in secret stores, never in shell history, source or Markdown:
   - Cloudflare: `cd worker`, then `npx wrangler secret put RAZORPAY_KEY_SECRET`. Paste at the interactive prompt. Repeat for `RAZORPAY_KEY_ID`. Do the same for any non-default Wrangler environment (`--env <name>`).
   - Local: edit `.env` in an editor. It is gitignored.
4. If the same webhook secret was ever stored alongside, rotate `RAZORPAY_WEBHOOK_SECRET` as well. Do this under **Webhooks** in the dashboard, then run `wrangler secret put`.
5. Verify the old key is dead: an authenticated call with the old pair must return 401 (for example, from a throwaway shell with history disabled). Then confirm a test checkout works end to end with the new pair.
6. Review Razorpay test-mode activity (orders, payments, API logs) from 2026-10-26 onward for unexpected use.
7. Record completion (date and who did it) here. **Until then, rotation status = PENDING.**

### History cleanup plan (PENDING — not executed; needs explicit approval)
Rotation makes the leaked value worthless. History rewriting only limits further exposure, and it is disruptive.
- **Impact:** rewriting changes every commit from `7adbb46` onward on `main`, `audit-fixes` and `varshith`. Three identities have authored here, including `varshithbairi` on `origin/varshith`. Every clone and open branch must be re-cloned or hard-reset, and any open PRs will break. Repository visibility could not be checked from this environment (`gh` is not installed). The initial commit "Clean repository for public release" suggests the repo may be public. If so, assume the value has already been harvested, which makes rotation the essential step.
- **Steps, once approved:**
  1. Rotate first.
  2. Coordinate with all collaborators to freeze pushes.
  3. Take a mirror backup: `git clone --mirror`.
  4. In a fresh mirror clone, run `git filter-repo --replace-text replacements.txt`. The replacements file maps the old value to the placeholder. Create it outside the repo and delete it afterwards.
  5. Verify that `git log --all -S` returns nothing.
  6. Force-push all affected branches (`main`, `audit-fixes`, `varshith`) with `--force-with-lease`.
  7. Ask GitHub Support to purge cached views and dangling commits, and check for forks.
  8. Collaborators re-clone.
  9. Clean local branches (`legacy-reel-increment-recovery`, `audit-fixes`) the same way.
- **Recommended:** enable GitHub Secret Scanning and Push Protection in the repository settings. Optionally run `npm run secret-scan:staged` from a pre-commit hook.

---

## F-009 — Cross-user restore read / path traversal

### Root cause
`GET /api/restore/chunk` took `backupId` from the query string and passed it to `fetchSnapshotRecords(uid, backupId)`. That function interpolated it into `users/${uid}/backup_snapshots/${backupId}/daily_data`. `fetch()` and `new URL()` normalise `../`, so a value such as `../../<victimUid>/backup_snapshots/<id>` escaped the caller's tree. The route checked that the caller had a PINNED restore claim, but never that `backupId` matched that claim's `pinnedSnapshotId`.

The same unvalidated identifier reached Firestore paths in three more places:
- `POST /api/restore` (`body.backupId`)
- `/api/backup/chunk` and `/api/backup/finalize` (`body.backupId`, a cross-user *write* variant)
- `/api/backup` and `/api/backup/init`, through `requestId`, which becomes part of the server-generated `backupId`

**Confirmed:** the new regression tests were run against the pre-fix Worker. A cross-user ID and a `../` traversal both returned **HTTP 200**, and 9 of the 10 new tests failed.

### Controls implemented (`worker/src/index.js`)
1. **Format allow-list:** `isValidBackupId` checks `^[A-Za-z0-9_-]{1,128}$` and rejects Firestore-reserved `__…__`. `isValidBackupRequestId` checks the same alphabet, up to 96 characters.
   - Real IDs all fit: `YYYY-MM-DD_<token>_req_<uuid>`, `legacy`, `legacy_backup_<uid>`.
   - Rejected: `/`, `\`, `.`, `%`, whitespace, control characters, non-ASCII characters, and empty or oversized values.
   - Encoded traversal is caught because `searchParams` decodes once, so `%2e%2e%2f` arrives as `../`. Double-encoded input still contains `%`.
2. **Ownership binding on `/api/restore/chunk`:** the server-side claim `daily_quota_claims/${uid}_<date>_RESTORE` is the authority.
   - The query `backupId` must equal `claim.pinnedSnapshotId` exactly, or the route returns **403 `RESTORE_NOT_AUTHORIZED`**. The same response is used for every non-pinned ID, so it is not an existence oracle. Another user's tree is never touched.
   - Records are fetched with the **claim's** ID, not the query's.
   - The check runs **before** the lease-renewal write, so unauthorized calls have no side effects.
3. **Expiry:** a claim that is still marked PINNED but is past `offlineGraceExpiresAtMs` returns **410** and is not renewed, even before the reconciler runs. The existing checks are unchanged: a missing session, wrong idempotency key, or EXPIRED/RELEASED claim returns 410.
4. **Related routes:**
   - `/api/restore` returns 400 for an invalid `body.backupId`. A stored pointer with an invalid shape is ignored and handled as no backup.
   - `/api/backup/chunk` and `/api/backup/finalize` return 400 for an invalid `backupId`.
   - `/api/backup` and `/api/backup/init` return 400 for an invalid `requestId`.
5. **Defense in depth:** `fetchSnapshotRecords` throws `INVALID_BACKUP_ID` if it ever receives an unsafe non-empty ID.

Unchanged: restore-session semantics, chunk size (200), ordering, pagination, legacy restore, and the heartbeat or lease durations. No Android code was modified.

### Tests added (`worker/test_runner.mjs`, F009-01 … F009-10)
The fixtures use realistic data: Firebase-style 28-character UIDs, `YYYY-MM-DD_1_req_<uuid>` IDs, and live claims created through the real `/api/restore` flow. A Firestore request recorder proves that the victim's path is never read or written.

| Test | What it covers |
|---|---|
| 01 | Owner's 250-record restore streams 2 chunks, with ordering and no duplicates |
| 02 | Another user's valid-looking ID returns 403, with no victim access and no oracle |
| 03 | The same user's non-pinned snapshot returns 403 |
| 04 | `../` and `..\` variants return 400 |
| 05 | URL-encoded, double-encoded, overlong-UTF-8, `%00` and `%2f..` inputs return 400 |
| 06 | Missing, empty, whitespace, dotted, non-ASCII, reserved and oversized IDs (129 and 5,000 characters) return 400 |
| 07 | No session, wrong key, EXPIRED, RELEASED, past grace window (not renewed), empty pin, and mismatch on a live session (no side effects) are all rejected |
| 08 | `/api/restore` traversal returns 400 and creates no claim; the victim's real ID returns 404 |
| 09 | Backup `chunk`, `finalize`, `init` and `/api/backup` reject unsafe IDs, with no cross-user write |
| 10 | Unit tests for the validators against real formats, and `fetchSnapshotRecords` refusing traversal |

### Commands and results
| Command | Result |
|---|---|
| `cd worker && node test_runner.mjs` (baseline, before changes) | 482 passed, 0 failed |
| `cd worker && npm test` (after) | **492 passed, 0 failed** (482 existing + 10 new) |
| Same suite against the pre-fix `index.js` (scratch copy) | **F009-02 … F009-10 failed (9)**; F009-01 (valid path) passed. One unrelated failure came from the scratch copy missing `wrangler.jsonc`. |
| `cd worker && node coupon_system.test.mjs` | 6 passed, 0 failed |
| `node --check worker/src/index.js` | OK |
| `npx wrangler deploy --dry-run` (local bundle only, nothing deployed) | OK |
| `npm run secret-scan` | OK: 344 tracked text files, 0 findings |
| Scanner self-test (temp repo containing the leaked value, an assignment and a PEM header) | 3 findings, exit 1, values not printed |

Note: in the pre-fix run, the validators were stubbed to `true` so the file would import. F009-01 passed there because valid restores already worked. F009-10 failed because of the stubs.

No ESLint or other lint configuration exists for the Worker.

## Remaining risks
- **Razorpay rotation is pending.** Until it is done, the exposed test secret may still be valid.
- **Git history still contains the secret** on `origin/main`, `origin/audit-fixes` and `origin/varshith`.
- The deployed Cloudflare `RAZORPAY_KEY_SECRET` value is unverified from the repo.
- Other Firestore paths still interpolate server-derived values without encoding, including the reconciler at `reconcileExpiredPins` and the purge routines. They now only receive IDs validated at creation, but encoding every path segment would be a stronger, broader hardening (out of scope here).
- A backup or restore created before this change with a non-conforming `requestId` would now be rejected. The Android client always sends `req_<uuid>` / `rst_<uuid>`, so this is not expected.
- The test mock resolves paths through `new URL().pathname` like production, but this is still a mock. A staging negative test with `../` is recommended before release.
- The regression tests and the scanner live in the working tree only; nothing is committed yet.
