# FINAL PLAN: Hylo Inbox Improvements (Reconciled)

Status: **READY FOR JASON SIGN-OFF (NO CODING STARTED)**
Repo: `Hylo` (`main` at `5675f7a`)
Companion docs: `docs/plans/WIRE-CONTRACT.md`, `docs/plans/2026-12-31-inbox-triage-implementation-map.md`
Board: `hylo` (`t_46a762f6` architect, `t_ca421e85` designer, `t_0ccf89ef` coder, `t_af5cff77` reviewer, `t_8317d9c5` qa — all 5/5 done)
Design direction: **Switchboard Ledger** layered onto existing **One Door** unified Inbox (`DIRECTION-wave1-m3e.md`, Atelier Switchboard tokens). Zero Play Store manifest/permission/FGS impact.

## Critical Corrections Caught by Review & Cross-Repo Reconciliation

1. **Cross-repo wire alignment (fixed 5 blocking mismatches):**
   - Auto-archive uses **`GET/POST /api/settings/auto-archive`** with **`days`** (NOT `/api/rules/global` and NOT `autoArchiveAfterDays`). `POST` returns `403` to `hi_*` in v1 → Hylo shows read-only status + `"Change on web"` hint (unless Jason unlocks `hi_*` writes).
   - **No invented `capabilities` array** anywhere (incl. `DemoInboxBackend`). Presence-based detection only (`auto_archive.days != null`, non-null `woke_at`, HTTP-400 probe for `supportsBulkSnooze`).
   - **Groupable/settle-able sources = `source == "cron"` ONLY** (fixes `deliveries.py` slug collision on long ad-hoc reports and removes `scheduler`/`routine` ambiguity).
   - **Room `v8 → v9` = 5-statement `MIGRATION_8_9`** (`wokeAtEpochSec`, `readAtEpochSec`, `autoArchiveExempt` on `inbox_items`; `autoArchiveDays`, `supportsBulkSnooze` on `inbox_servers`; NO `supportsWokeAt`, NO `@ColumnInfo(defaultValue)`, register in **both** `build :516` and `buildInMemory :529`).
   - **Outbox constant = `KIND_BULK_ACTION = "bulk_action"`** (keep `KIND_BULK_READ` replayable).
2. **Real canonical Gateway contracts verified (corrections to Architect/IM drafts):**
   - `inbox.list` **max is `200`** (`gateway/session_inbox.py:33`, newest 200 marked IDs only).
   - `session.list` canonical default is **`limit = 200`**, `scope = "stored"`, **`picker = true`** (needed for `pinned`!). Canonical rows have **no `_lineage_*` fields** — drop those DTO additions and the false plugin-parity claim.
   - `session.info` **exists** (`canonical.py:275`) and returns `archived` — **no `revision` or `running` fields**. Note `CanonicalParams` is `extra="forbid"`, so run a single read-only live probe for `SessionInfoParams(profile=...)` before building Tier-3!
   - `DemoGatewayBackend.kt:1711-1714` accepts non-canonical `scope="archived"` — clean up so demo matches real contracts.
3. **Two real outbox race bugs must be fixed FIRST (Phase 1A):**
   - `getPendingItemMutationRemoteIds` filters `remoteItemId IS NOT NULL`, blinding `preserveLocalFlags` to bulk rows (`remoteItemId = null`).
   - `syncNow` snapshots pending IDs before `GET /api/sync` while `enqueueItemStateMutation` writes outside `syncMutexFor`. Fix with atomic `@Transaction` write+enqueue and per-page `@Transaction` merge re-reading pending IDs.
   - **HTTP 400 fallback placement**: bulk-snooze downgrade + per-item fallback MUST live inside `replaySingleMutation`'s `KIND_BULK_ACTION` branch *before* `PERMANENT_CLIENT_ERROR_CODES` deletes the mutation!

## Architecture & Phasing

### Phase 1A — Foundation (Zero dependency on `hermes-inbox` v2.8)
- `HyloDatabase` `v8 → v9`: 5-statement `MIGRATION_8_9` + `9.json`, both SQLite drivers (`SQLiteConnection` + `SupportSQLiteDatabase`), zero FTS4 trigger changes (explicit columns verified in `8.json:949-952`), preserve `findLocalIdsChunk` + `@Update` (never `REPLACE`).
- `HermesInboxModels` additive DTOs (`woke_at`, `read_at`, `auto_archive_exempt`, bulk `snoozed_until`, `auto_archive: {days, locked}`).
- `HermesInboxRepository`: atomic `@Transaction` local-write + outbox enqueue, `collectAllPendingItemIds` parsing bulk payloads, per-page `@Transaction` merge, `KIND_BULK_ACTION` + HTTP-400 per-item snooze downgrade/fallback (plus expired-snooze drop).
- `core/protocol`: add `GatewayMethods.SESSION_INFO` + canonical `SessionInfoParams/Result` (after G3 live probe); extract shared **3-retry `mutateSessionArchiveWithRetry`** helper (`ChatsHubViewModel` + `RoutinesViewModel`, upgrading from 1 retry).
- `HyloPreferencesRepository`: global keys `inboxGroupByJob` (default `true` when eligible cron groups exist) and `inboxSortOrder` (`newest` | `oldest`; defer `by_profile`).

### Phase 1B — Paired Hermes Inbox UX (`Switchboard Ledger`)
- Preserve **One Door** rail; add toggleable `cron`-only job grouping (`"N other runs"` disclosure drawer + unread-run pill) on `Inbox` and upgrade `Activity`'s `activityLatestPerJob` from drop-older to expandable drawer.
- Client-side `cron`-only **settle-older-on-open** (strict older `ts <` or `ts == && remoteId <`, snooze-guarded) via `KIND_BULK_ACTION` (`read`), with **8s snapshot Undo Snackbar** (no extra opt-out setting in v1).
- Contextual multi-select bulk dock clearing `LocalHyloFloatingBarInset` (Archive/Restore, Snooze, Mark Read/Unread, Select All/Clear selection with polite TalkBack live-region).
- Shared `InboxSnoozeMenu` (**5 presets at 9:00 AM**: `1h`, `3h`, `Tomorrow 9:00 AM`, `In 3 days 9:00 AM`, `Next Monday 9:00 AM`, + `Clear snooze`) wired into reader, bulk dock, and card overflow.
- `"Back from snooze"` calm non-color-only badge + `MAX(tsEpochSec, wokeAtEpochSec)` sort; `observeUnreadCountsByProfile` counts in `Profiles v` dropdown; `Newest` / `Oldest` sort.

### Phase 1C — Built-in Gateway Routine Inbox Consolidation
- Extract shared **`BuiltInGatewayInboxPane.kt`** replacing duplicated `CronInboxPane` in `CronRoutinesPane.kt`.
- `RoutinesViewModel`: multi-profile `inbox.list(limit = 200)` fan-out with partial-failure retention + named failed-profile strip; wire `GatewayEvent.SessionsChanged` live refresh; `[bot:...]` prefix strip; search pill; `cron`-groupable `"N other runs"` + settle-older-on-open.
- Two-way archive via `session.mutate` (`operation="archive"`, 3-retry `revision_conflict`, UUID `request_id`, `SessionSummaryDao.setArchived` sync, 8s Undo).
- Tiered archived-state inference: `SessionSummaryDao` warm cache → `session.list(limit=200, scope="stored", picker=true)` (no lineage claim) → bounded `≤6` `session.info` probes (TTL 15s, `-32601` circuit breaker).
- **CUT:** local-only snooze and client-side auto-archive timer in Built-in Gateway mode.

### Phase 1D — Offline Demo Mode & Tests
- One demo seed manifest (grouped `cron` pair, 1 woken, 1 snoozed, 1 archived) updating `OfflineDemoModeIntegrationTest.kt:323` in the same commit; stateful `DemoGatewayBackend` (`INBOX_READ` honors `read`, canonical `SESSION_INFO`, remove non-canonical `scope="archived"`).
- No new wipe hooks needed (existing `ON DELETE CASCADE` on `machines` + `DemoModeController` reset cover all new columns; global prefs stay out of demo wipe).

### Phase 2 — After `hermes-inbox` v2.8 Lands
- Auto-archive card in **Archive view header only** (no `NotificationControlPlanePane` mirror!), gated on `server.autoArchiveDays != null` (read-only + `"Change on web"` if `hi_*` stays `403`, or editable if Jason flips OQ).
- Live end-to-end sync verification of `woke_at`, `read_at`, `auto_archive_exempt`, server bulk snooze/unsnooze, and optional `views.unread_cron_jobs` badge mode.

## Explicitly Cut / Deferred
- `capabilities` array; `supportsWokeAt` column; `NotificationControlPlanePane` auto-archive mirror; `inboxSettleOlderOnOpen` toggle; per-machine group/sort prefs; local-only Gateway snooze; drag-to-reorder profile chips; `sort=profile` (`By profile`); `_lineage_*` DTOs.

## Verification Gates (Host Memory Guard!)
Run sequentially, **never concurrently**:
`./gradlew --no-daemon --max-workers=1 -Dorg.gradle.parallel=false :core:database:testDebugUnitTest` → `:core:protocol:testDebugUnitTest` → `:core:network:testDebugUnitTest` → targeted `:app:testFossDebugUnitTest` (inbox, routines, demo, `R6HardeningTest`), then `./gradlew --stop`.
Critical tests: `MIGRATION_8_9` on real v8 DB across both SQLite drivers + FTS4 search, concurrent `syncNow` + `markReadByRemoteIds`, HTTP-400 bulk-snooze downgrade before drop, DST snooze presets + live `clockSecFlow` expiry, `session.list` truncation/pinned-only matrix, 840dp 2-pane vs 320dp/200%-font dock + snackbar + IME inset hit-testing.

## Open Questions for Jason (with recommendations)
1. **Group-by-job default:** ON when eligible `cron` groups exist (rec, 3/4 artifacts agree) vs OFF for zero-surprise?
2. **Keep `In 1 hour` snooze preset?** Keep (5 options at 9:00 AM, rec) vs drop for 4?
3. **Built-in Gateway local-only snooze:** Confirm CUT/DEFER for v1 (rec)?
4. **Tier-2 `session.list` inference:** Keep full 3-tier (`SessionSummaryDao` → `session.list(200, picker=true)` → `≤6` `session.info`) (rec) vs simpler v1 (warm cache + `session.info` only)?
5. **Pre-build live probes:** OK to run two read-only Gateway WS RPC probes (`session.info` with `profile`, and `session.list(limit=200, picker=true)`) before Phase 1C coding starts?
6. **Tab badge unit when grouped:** Keep total unread items in Phase 1 (rec, matches OS notification badges) and revisit `views.unread_cron_jobs` in Phase 2?
