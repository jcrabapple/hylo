# Hylo Inbox Improvements: Implementation Map (Regenerated from FINAL-PLAN)

**Status:** RECONCILED IMPLEMENTATION MAP — READY FOR `coder` AFTER SIGN-OFF (NO CODING STARTED)
**Repo:** `Hylo` (`main` at `5675f7a`)
**Source of Truth:** `docs/plans/2026-12-31-inbox-triage-upgrades-plan.md` + `docs/plans/WIRE-CONTRACT.md`
**Supersedes:** Wave 1 `IMPLEMENTATION-MAP.md` (removes stale 8 AM wording, 4-statement migration, `autoArchiveAfterDays`, `/api/rules/global` auto-archive path, `capabilities` array, `supportsWokeAt`, `inboxSettleOlderOnOpen`, `NotificationControlPlanePane` mirror, `sort=profile`, `session.list(500)`, `_lineage_*` DTOs, `SessionInfoResult(revision, running)`, and wrong `HermesInboxRepositoryAndViewModelTest.kt:1416` citation).

---

## 0. Verified Baseline at HEAD (`5675f7a`)

1. **Room schema:** `HyloDatabase` (`core/database/.../HyloDatabase.kt:59`) is **`version = 8`** (`exportSchema = true`). Every migration overrides **both** `migrate(connection: SQLiteConnection)` and `migrate(db: SupportSQLiteDatabase)` (`MIGRATION_7_8` at `:475`). Both `build(...)` (`:516`) and `buildInMemory(...)` (`:529`) register migrations and end at `MIGRATION_7_8`. `8.json` has `identityHash = "bde2ce9c8bd8339c6ccdbd77fd6a5b00"`. Doc comments in `HermesInboxEntities.kt` still say `Room v6` (stale).
2. **Existing `Inbox Rethink` / One Door baseline:**
   - One Door rail in `HermesInboxWorkspace.kt` (`InboxUnifiedFilterRail :1563`, comment `:1649`); `FILTER_FILES = "files"` (`HermesInboxRepository.kt:1534`).
   - `observeUnreadCounts` (`HermesInboxDao.kt:277`), `observeNextSnoozeExpiry` (`:218`), `markItemsReadByRemoteIds` (`:492`), `markReadByRemoteIds` (`HermesInboxRepository.kt:722`), `latestUnreadExplicitItem` (`InboxBindings.kt:113`), live snooze expiry clock advance (`HermesInboxViewModel.kt:339-357`).
   - `collapseActivityLatestPerJob` (`HermesInboxViewModel.kt:992`) currently drops older rows instead of expanding them.
3. **Existing M3E selection precedent:** `ChatsHubScreen.kt` + `ChatsHubViewModel.kt` implement `isSelectionMode`, long-press entry, swipe disabling during selection, and `ChatsBatchSelectionBar`.
4. **Canonical Gateway facts (verified outside Hylo):**
   - `inbox.list` max is **`200`** (`gateway/session_inbox.py:33`, newest 200 marked IDs only).
   - `session.list` canonical default is **`limit = 200`**, `scope = "stored"`, **`picker = true`** (required to populate `pinned` / `last_active_at`). Canonical rows have **no `archived` and no `_lineage_*` fields**.
   - `session.info` **exists** (`canonical.py:275`) and returns `archived` (**no `revision`, no `running`**). `CanonicalParams` uses `extra="forbid"` (`contracts/base.py:18,34-36`), so **run the live probe for `SessionInfoParams(profile=...)` before implementing Phase 1C Tier 3**.
5. **Pre-build live probes (read-only, run before Phase 1C):**
   - Probe 1 (G3): `session.info` with `{"session_id": "<id>", "profile": "<p>"}` — confirm whether host-scoped routing strips `profile` before `extra="forbid"` validation (if `4000`, drop `profile` from `SessionInfoParams`).
   - Probe 2 (C10): `session.list` with `{"scope": "stored", "limit": 200, "picker": true}` — confirm acceptance and `pinned` presence.

---

## 1. File-by-File, Class/Function Change Map

### 1.1 `:core:protocol`
| File | Symbol | Change |
| :--- | :--- | :--- |
| `core/protocol/.../JsonRpcFrames.kt` | `GatewayMethods` | Add `const val SESSION_INFO: String = "session.info"`. |
| `core/protocol/.../SessionAndPromptModels.kt` | `SessionInfoParams`, `SessionInfoResult` | Add `@Serializable data class SessionInfoParams(@SerialName("session_id") val sessionId: String, val profile: String? = null)` *(drop `profile` if Probe 1 returns `4000`)* and `SessionInfoResult(@SerialName("session_id") val sessionId: String = "", val archived: Boolean? = null, val title: String? = null, @SerialName("started_at") val startedAt: Double? = null, @SerialName("last_active_at") val lastActiveAt: Double? = null)`. **Do NOT add `revision` or `running`** (`InboxItem.running` carries running state). **Do NOT add `_lineage_*` fields** to `CanonicalSessionListRow`. |
| `core/protocol/.../Wave4RoutinesModels.kt` | `InboxItem` | Keep wire DTO untouched (`ignoreUnknownKeys = true`). Wrap in app-layer `GatewayInboxEntry` instead. |

### 1.2 `:core:database`
| File | Symbol | Change |
| :--- | :--- | :--- |
| `core/database/.../entity/HermesInboxEntities.kt` | `InboxItemEntity` | Add `val wokeAtEpochSec: Double? = null`, `val readAtEpochSec: Double? = null`, `val autoArchiveExempt: Boolean = false`. **No `@ColumnInfo(defaultValue)`** (matches repo convention). Refresh stale `Room v6` KDoc comments. |
| `core/database/.../entity/HermesInboxEntities.kt` | `InboxServerEntity` | Add `val autoArchiveDays: Int? = null` (`null` = server does not expose `summary.auto_archive`, `0` = off, `>0` = active days) and `val supportsBulkSnooze: Boolean? = null` (`null` = unknown, `true`/`false` after HTTP-400 probe). **Do NOT add `supportsWokeAt`.** |
| `core/database/.../entity/HermesInboxEntities.kt` | `InboxPendingMutationEntity` (`:292-295`) | Add `const val KIND_BULK_ACTION: String = "bulk_action"`. Keep `KIND_BULK_READ = "bulk_read"` replayable for in-flight upgrade rows. |
| `core/database/.../dao/HermesInboxDao.kt` | `HermesInboxDao` | 1. Add `updateAutoArchiveDays(machineId, days)` and `updateSupportsBulkSnooze(machineId, supported)`.<br>2. Add chunked (`IN_CLAUSE_CHUNK_SIZE = 500`) local-state methods: `markItemsArchivedByRemoteIds`, `markItemsSnoozedByRemoteIds`, `markItemsUnreadByRemoteIds` (alongside existing `markItemsReadByRemoteIds :492`).<br>3. Add `observeUnreadCountsByProfile(machineId, nowSec): Flow<List<InboxProfileUnreadCount>>` counting unread, unarchived, un-snoozed rows in `results`/`delivery` grouped by `TRIM(profileName) COLLATE NOCASE`.<br>4. Order active Inbox queries (`observeUnifiedInboxItems`, `observeItemsByLane`, `observeAttentionItems`) by `MAX(tsEpochSec, COALESCE(wokeAtEpochSec, 0.0)) DESC, remoteId DESC` (UI flips to `ASC` for `OLDEST`).<br>5. Preserve `findLocalIdsChunk (:393)` + chunked `@Update` inside `upsertItems (:410)` (never `REPLACE`).<br>6. Keep `getPendingMutations (:650)` available to repository's bulk-ID parser. |
| `core/database/.../HyloDatabase.kt` | `@Database (:59)`, `MIGRATION_8_9`, `build (:516)`, `buildInMemory (:529)` | Bump `version = 9`. Add 5-statement manual `MIGRATION_8_9` overriding both `SQLiteConnection` and `SupportSQLiteDatabase`. Register `MIGRATION_8_9` in **both** `build (:516)` and `buildInMemory (:529)`. |
| `core/database/.../prefs/HyloPreferencesRepository.kt` | `UserPreferences`, `HyloPreferencesRepository` | Add **global** keys only:<br>- `inboxGroupByJob: Boolean = true` *(toggleable; collapses `source == "cron"` only when an eligible group exists)*<br>- `inboxSortOrder: InboxSortOrder = InboxSortOrder.NEWEST` (`NEWEST`, `OLDEST` — **no `BY_PROFILE`**)<br>**Do NOT add `inboxSettleOlderOnOpen`.** **Do NOT add per-machine prefs.** **Do NOT add Built-in Gateway local snooze storage.** |

### 1.3 `:core:network`
| File | Symbol | Change |
| :--- | :--- | :--- |
| `core/network/.../inbox/HermesInboxModels.kt` | `InboxItemListDto (:91)`, `InboxItemDetailDto (:116)` | Add `@SerialName("woke_at") val wokeAt: Double? = null`, `@SerialName("read_at") val readAt: Double? = null`, `@SerialName("auto_archive_exempt") val autoArchiveExempt: Int? = null`. |
| `core/network/.../inbox/HermesInboxModels.kt` | `InboxSummaryResponse (:25)` | Add `@SerialName("auto_archive") val autoArchive: InboxAutoArchiveSummary? = null` (`data class InboxAutoArchiveSummary(val days: Int = 0, val locked: Boolean = false)`), optional `views.inboxGroups` (`@SerialName("inbox_groups")`) and `views.unreadCronJobs` (`@SerialName("unread_cron_jobs")`) for Phase 2. **NO `capabilities` field.** |
| `core/network/.../inbox/HermesInboxModels.kt` | `InboxBulkMutationRequest (:454)` | Add `@SerialName("snoozed_until") val snoozedUntil: Double? = null` and `@SerialName("return_undo") val returnUndo: Boolean? = null` (with `toJsonObject()` helper so explicit `null`/fields serialize cleanly). Keep `InboxMutationRequest (:434)` (`clearSnooze` sends `snoozed_until: 0`). |
| `core/network/.../inbox/HermesInboxModels.kt` | `InboxAutoArchiveSettingsResponse` | New DTO for `GET /api/settings/auto-archive`: `data class InboxAutoArchiveSettingsResponse(val days: Int = 0, val locked: Boolean = false, val source: String = "default")`. *(Do NOT touch `InboxGlobalRulesDto` / `InboxRulesUpdateRequest`.)* |
| `core/network/.../inbox/HermesInboxApiClient.kt` | `bulkMutate (:203)`, `getAutoArchiveSettings` | Update `bulkMutate (:203)` to serialize `request.toJsonObject().toString()`. Add `suspend fun getAutoArchiveSettings(serverConfig: InboxServerConfig? = null)` calling `GET /api/settings/auto-archive`. *(In v1 `POST /api/settings/auto-archive` returns `403` to `hi_*` device tokens — only add `POST` if Jason approves `hi_*` writes.)* |
| `core/network/.../GatewaySessionEngine.kt` (or `GatewaySessionMutations.kt`) | `mutateSessionArchiveWithRetry`, `listSessionsWithLegacyFallback` | Extract shared **3-retry** `session.mutate` (`operation = "archive"`, `UUID` `request_id`, fresh `revision` from `errorData["revision"]` on `revision_conflict`/`stale_generation`, `-32601` fallback to `SESSION_ARCHIVE`) and shared `session.list(limit = 200, scope = "stored", picker = true)` legacy fallback. Reuse from `ChatsHubViewModel` (upgrades `:2308` from 1 retry to 3) and `RoutinesViewModel`. |
| `core/network/.../demo/DemoInboxBackend.kt` | `DemoInboxRecord`, `buildRoomSeedData (:516)`, `/api/bulk (:787-815)`, `/api/summary`, `/api/settings/auto-archive` | **One unified seed manifest** (updating `OfflineDemoModeIntegrationTest.kt:323` in the **same commit**): grouped `source="cron"` pair (sharing `groupKey`), 1 woken (`wokeAt != null`), 1 snoozed (`snoozedUntil > now`), 1 archived (`archived = true`), plus existing non-cron variety. Add `wokeAt`, `readAt`, `autoArchiveExempt` to DTOs. Extend `/api/bulk` (`:799-806`) for `"snooze"` (validating finite future `snoozed_until`) and `"unsnooze"`. Return `auto_archive = {days, locked}` on `/api/summary` and `GET /api/settings/auto-archive` (`POST` returns `403` to device tokens to mirror real v2.8). **NO `capabilities` array.** |
| `core/network/.../demo/DemoGatewayBackend.kt` | `SESSION_LIST (:1712)`, `INBOX_LIST (:2230)`, `INBOX_READ (:2248)`, `SESSION_INFO` | Remove non-canonical `"archived"` branch at `:1712` so demo matches canonical `scope: "live" \| "stored"`. Make `INBOX_LIST` return >=2 runs of one `cron` job for grouping demos. Make `INBOX_READ (:2248)` honor `params.read` instead of hardcoding `unread = false`. Add `GatewayMethods.SESSION_INFO` returning canonical fields only (`session_id`, `archived`, `title`, `started_at`, `last_active_at` — **no `revision`/`running`**). |

### 1.4 `:app` — Paired Hermes Inbox (`ui/inbox/`)
| File | Symbol | Change |
| :--- | :--- | :--- |
| `app/.../ui/inbox/HermesInboxRepository.kt` | `syncNow (:395)`, `fetchItemDetail (:634)`, `markReadByRemoteIds (:722)`, `enqueueItemStateMutation (:1066)`, `flushPendingMutationsLocked (:1121)`, `replaySingleMutation (:1160)` | 1. Map `wokeAt`, `readAt`, `autoArchiveExempt` from DTOs; persist `server.autoArchiveDays` from `summary.autoArchive?.days`.<br>2. **Fix outbox races first (Phase 1A)** — exact design in Section 3.<br>3. Add `bulkMutateItems(machineId, remoteIds, action, snoozedUntilEpochSec = null)` chunked at `BULK_MUTATION_MAX_IDS = 5_000 (:1549)`, writing `KIND_BULK_ACTION`.<br>4. Add `observeUnreadCountsByProfile(machineId, nowSec)`. |
| `app/.../ui/inbox/HermesInboxViewModel.kt` | `HermesInboxUiState`, `InboxControlsState`, `InboxUndoBatch`, methods | 1. Add `InboxSortOrder` (`NEWEST`, `OLDEST`), `expandedGroupKeys: Set<String>`, `isSelectionMode`, `selectedRemoteIds`, `profileUnreadCounts`.<br>2. Replace `collapseActivityLatestPerJob (:992)` with non-destructive `groupCronItems(...)` emitting `InboxFeedRow.Single` or `InboxFeedRow.JobGroup(latest, otherRuns, unreadCount, isExpanded)`. **Strictly `source == "cron"` ONLY** (never `delivery`, `scheduler`, `kanban`, `artifact`, `note`, `delegation`, `process`). Apply to `Inbox` (when `inboxGroupByJob` is on) and `Activity` (always upgraded to expandable drawer).<br>3. **`openItem` settle-older (client-side, v1):** when opening a `source == "cron"` run from a grouped view, collect strictly older matching runs (`profileName` eq ignoreCase, `groupKey` eq, `source == "cron"`, `!archived`, `!read`, un-snoozed, `(ts < opened.ts || (ts == opened.ts && remoteId < opened.remoteId))`) and dispatch `KIND_BULK_ACTION` (`action = "read"`) + **8s snapshot Undo**. **Do NOT pass server `settle_older: true` in v1** (avoids double-mutation with client bulk read).<br>4. Selection mode: `enterSelectionMode`, `toggleItemSelection`, `selectAllVisible`, `clearSelection`, `bulkSetRead`, `bulkSetArchived`, `bulkSnooze`. Exit selection on filter/search/profile/lane change.<br>5. Upgrade `InboxUndoAction` → `InboxUndoBatch(machineId, field, snapshots: List<InboxItemUndoSnapshot>)`. |
| `app/.../ui/inbox/InboxBindings.kt` | `InboxHubBindings`, `mapToWorkspaceState` | Wire `groupByJob`, `sortOrder`, `expandedGroupKeys`, `profileUnreadCounts`, `isSelectionMode`, `selectedRemoteIds`, `autoArchiveDays`, `autoArchiveLocked`, selection/bulk/sort/group callbacks. |
| `app/.../ui/inbox/HermesInboxWorkspace.kt` | `HermesInboxWorkspace`, `InboxListPane`, `InboxUnifiedFilterRail (:1563)`, `SwipeableInboxItemCard` | 1. Keep One Door grammar; add `Sort` (`Newest` \| `Oldest`) and `Group by job` toggle cleanly without bloating chip rail; show unread counts in `Profiles ▾` dropdown.<br>2. Render `InboxFeedRow.JobGroup` with unread-run pill + **`"N other runs"`** disclosure drawer (separate TalkBack node, `>=48dp` targets, swipe disabled on grouped parent or clearly scoped).<br>3. Contextual M3E selection dock above `LocalHyloFloatingBarInset (:246,:365,:996)` with measured dock height + 24dp bottom list padding; disable `SwipeToDismissBox` during selection mode; `Select all` → `Clear selection` polite live-region announcement.<br>4. **8s Undo Snackbar** (`SnackbarDuration.Indefinite` + 8_000ms auto-dismiss coroutine, replacing `SnackbarDuration.Short :262`).<br>5. Calm non-color-only `"Back from snooze"` badge (`wokeAtEpochSec != null && !read`).<br>6. **Archive view header only** (Phase 2): auto-archive status card gated on `server.autoArchiveDays != null`, read-only + `"Change on web"` hint while `POST` returns `403` to `hi_*` (shows env-locked notice when `locked == true`).<br>7. Remove inline `BuiltInGatewayInboxPane (:329)` / `FallbackGatewayInboxCard (:645)` after extracting to `BuiltInGatewayInboxPane.kt`. |
| `app/.../ui/inbox/InboxItemReaderScreen.kt` | `InboxSnoozeMenu (:905-939)`, `computeSnooze* (:1206-1227)` | 1. Extract shared `internal fun InboxSnoozePresetsMenu(...)` (reused by reader, bulk dock, card overflow).<br>2. **5 presets at 9:00 AM local + clear:** `In 1 hour`, `In 3 hours`, `Tomorrow 9:00 AM` (change `withHour(8)` at `:1212` → `9`), `In 3 days 9:00 AM`, `Next Monday 9:00 AM` (strictly next week's Monday even if tapped Monday 08:59; replaces `Next week` at `:1219-1227`), plus `Clear snooze`.<br>3. Display `"Back from snooze"` badge in reader metadata when `item.wokeAtEpochSec != null`. |
| `app/.../ui/inbox/NotificationControlPlanePane.kt` | — | **NO CHANGE** (auto-archive lives in Archive view header only; NCP governs alert delivery). |

### 1.5 `:app` — Built-in Gateway Routine Inbox (`ui/inbox/BuiltInGatewayInboxPane.kt` + `ui/routines/`)
| File | Symbol | Change |
| :--- | :--- | :--- |
| `app/.../ui/inbox/BuiltInGatewayInboxPane.kt` *(extracted)* | `BuiltInGatewayInboxPane` | Single shared composable replacing both `HermesInboxWorkspace.kt:329` and `CronInboxPane` (`CronRoutinesPane.kt:2810`, `RoutinesHubScreen.kt:312-316`). Migrate `RoutinesTestTags.INBOX_ITEM_PREFIX` tag. Includes search pill, `All`/`Unread`/`Archived` filter, `cron`-only `"N other runs"` grouping (honest `"loaded"` note since `inbox.list` caps at 200), `[bot:...]` prefix strip, 2-way Archive/Restore, settle-older-on-open, failed-profiles banner, 8s Undo. **NO local-only snooze.** |
| `app/.../ui/routines/RoutinesModels.kt` | `RoutinesUiState`, `GatewayInboxEntry` | Add `GatewayInboxEntry(profileName, item, isArchived: Boolean? = null)` plus search/filter/sort/expanded/failedProfiles/undo state. Keep `inboxItems: List<InboxItem>` for backwards compatibility. |
| `app/.../ui/routines/RoutinesViewModel.kt` | `init (:264)`, `refreshInbox (:1271)`, `markInboxItemRead` | 1. Wire `GatewayEvent.SessionsChanged` (`GatewayEvents.kt:568`) alongside `CronChanged`/`TriggersChanged` (`:264`) to trigger live inbox refresh.<br>2. Raise `InboxListParams.limit` from `50 (:1282)` to **`200`** (canonical max); fan out across known profiles, retaining stale items for failed profiles in `failedInboxProfiles`.<br>3. Add `archiveGatewayInboxItems` calling shared 3-retry `mutateSessionArchiveWithRetry` (`operation = "archive"`, `UUID` `request_id`, excludes `item.running`, updates `SessionSummaryDao.setArchived`, marks unread archived items read, 8s Undo).<br>4. Add **tiered archived-state inference** (gated by `ARCHIVED_SYNC_TTL_MS = 15_000L`, active Inbox tab only, `coordinateEpoch (:198-202)` guarded):<br>&nbsp;&nbsp;• Tier 1: `SessionSummaryDao.listForProfile` warm cache.<br>&nbsp;&nbsp;• Tier 2: `session.list(limit = 200, scope = "stored", picker = true)` (no lineage claim; if `sessions.size < 200`, or `pinned`-excluded `unpinnedMinStart` reach check).<br>&nbsp;&nbsp;• Tier 3: bounded **`≤6` `session.info` probes** per refresh (`probedKeysThisEpoch` memo, `-32601` circuit breaker).<br>5. Add `openGatewayInboxItem` settling strictly older `!running` runs of same `(profileName, jobKey)` via `inbox.read`. |
| `app/.../ui/routines/CronRoutinesPane.kt` | `CronInboxPane (:2810)` | Delegate directly to `BuiltInGatewayInboxPane(...)`; delete duplicate `InboxEntryCard (:2894)`. |

---

## 2. Exact Room Migration `MIGRATION_8_9` (5 Statements)

- **Manual `Migration(8, 9)`** overriding both `migrate(connection: SQLiteConnection)` and `migrate(db: SupportSQLiteDatabase)` (dual SQLite drivers: `BundledSQLiteDriver` + `AndroidSQLiteDriver`).
- **Exact `MIGRATION_8_9_STATEMENTS` (5 statements):**
  1. ``ALTER TABLE `inbox_items` ADD COLUMN `wokeAtEpochSec` REAL``
  2. ``ALTER TABLE `inbox_items` ADD COLUMN `readAtEpochSec` REAL``
  3. ``ALTER TABLE `inbox_items` ADD COLUMN `autoArchiveExempt` INTEGER NOT NULL DEFAULT 0``
  4. ``ALTER TABLE `inbox_servers` ADD COLUMN `autoArchiveDays` INTEGER``
  5. ``ALTER TABLE `inbox_servers` ADD COLUMN `supportsBulkSnooze` INTEGER``
- **FTS4 safety verified:** `8.json:949-952` defines 4 `room_fts_content_sync_inbox_items_fts_*` triggers with explicit column lists (`docid,title,summary,body,groupLabel,profileName,source`, no `SELECT *`). Additive `ALTER TABLE` leaves `rowid` and all triggers untouched. **Do NOT rebuild `inbox_items_fts`.**
- **Registration:** add `MIGRATION_8_9` to **both** `HyloDatabase.build (:516)` and `HyloDatabase.buildInMemory (:529)`.
- **Schema JSON checklist:** export `9.json`, diff vs `8.json` (verify `version == 9`, exact 5 columns, **no `defaultValue`** on `autoArchiveExempt` in `9.json` because Kotlin omits `@ColumnInfo(defaultValue)`, and byte-identical `inbox_items_fts` `createSql` + `contentSyncTriggers`).
- **Unpair / Demo wipe:** zero new wipe hooks needed (`inbox_items`/`inbox_servers` cascade via FK to `machines` in `HermesInboxEntities.kt:16-22`). Global prefs (`inboxGroupByJob`, `inboxSortOrder`) stay outside demo wipe by design.

---

## 3. Outbox & SSE Race Fixes (Blocking Phase 1A Prerequisite)

1. **Bug #1 — Bulk rows invisible to `preserveLocalFlags`:** `getPendingItemMutationRemoteIds` (`HermesInboxDao.kt:518`) filters `remoteItemId IS NOT NULL`, ignoring `KIND_BULK_READ` / `KIND_BULK_ACTION` (`remoteItemId = null`).
   - **Fix:** Add `collectAllPendingItemIds(machineId)` parsing both `remoteItemId != null` and JSON `ids` inside `KIND_BULK_READ` / `KIND_BULK_ACTION` payloads.
2. **Bug #2 — `syncNow` TOCTOU:** `syncNow (:395)` snapshots `pendingItemIds` at `:418` before `GET /api/sync`, while `enqueueItemStateMutation (:1066)` writes Room + outbox outside `syncMutexFor`.
   - **Fix:** Wrap optimistic local write + outbox enqueue in one Room `@Transaction`, and perform each sync page's `collectAllPendingItemIds` + `getItemsByRemoteIds` + `upsertItems` inside one Room `@Transaction` (same inside `fetchItemDetail :634`).
3. **CRITICAL — HTTP 400 fallback BEFORE permanent-error drop:** `flushPendingMutationsLocked (:1135-1137)` deletes any mutation matching `PERMANENT_CLIENT_ERROR_CODES (:1560)` (includes `400`).
   - **Fix:** Place the bulk-snooze HTTP-`400`/`422` handling **inside `replaySingleMutation (:1160)`'s `KIND_BULK_ACTION` branch**, *before* throwing out to `flushPendingMutationsLocked`:
     - If `snoozed_until` is already in the past (`<= now`), drop the expired snooze mutation cleanly and let sync reconcile.
     - If the server rejects `action = "snooze" | "unsnooze"` with `400`/`422` (e.g. `hermes-inbox` v2.7 `"bad action"`), mark `server.supportsBulkSnooze = false` and fall back to per-item `apiClient.mutateItem(...)` (`clearSnooze` sends `snoozed_until: 0`).
4. **Snapshot Batch Undo:** FIFO `mutationId` ordering guarantees Undo revert replays after the original mutation. `InboxUndoBatch` carries per-item `previousRead`, `previousStarred`, `previousArchived`, `previousSnoozedUntilEpochSec`, grouped by prior value on Undo.

---

## 4. Ordered Implementation Phases & `REDCHECK` Targets

1. **Phase 1A (Foundation):** `MIGRATION_8_9` + `9.json`, `HermesInboxModels` additive DTOs (no `capabilities`), outbox race fixes + `KIND_BULK_ACTION` + HTTP-400 fallback, `core/protocol` `SESSION_INFO` (post-Probe 1) + shared 3-retry `mutateSessionArchiveWithRetry` & `listSessionsWithLegacyFallback`, global `HyloPreferencesRepository` keys.
   - *REDCHECK:* Remove bulk-ID parsing in `collectAllPendingItemIds` or `@Transaction` re-check → concurrent `syncNow` + `markReadByRemoteIds` test fails; throw raw HTTP 400 from `KIND_BULK_ACTION` → v2.7 fallback test drops snooze silently.
2. **Phase 1B (Paired Inbox UX):** `cron`-only grouping (`"N other runs"`) + Activity drawer upgrade, client-side settle-older-on-open + 8s snapshot Undo, contextual bulk dock clearing `LocalHyloFloatingBarInset`, shared 5-preset **9:00 AM** `InboxSnoozePresetsMenu`, `"Back from snooze"` badge + `MAX(tsEpochSec, wokeAtEpochSec)` sort, `observeUnreadCountsByProfile`, `NEWEST`/`OLDEST` sort.
   - *REDCHECK:* Change `ts < opened.ts` guard to include newer runs → newer unread run falsely marked read; change `withHour(9)` back to `8` or `Next Monday` same-day bug → DST/Monday preset test fails.
3. **Phase 1C (Built-in Gateway Consolidation):** Extract `BuiltInGatewayInboxPane.kt`, delete duplicate `InboxEntryCard`, wire `SessionsChanged`, `inbox.list(200)` multi-profile fan-out with partial-failure retention, 3-retry `session.mutate(archive)` + `SessionSummaryDao.setArchived`, 3-tier archived-state inference (`picker=true`, `≤6` `session.info` probes, TTL 15s, `-32601` circuit breaker), `[bot:...]` strip, search, `cron`-only grouping + settle-older.
   - *REDCHECK:* Pass `scope="archived"` or omit `picker=true` → truncation/pinned-only inference test fails; break `coordinateEpoch` guard → `R6HardeningTest` fails.
4. **Phase 1D (Offline Demo Mode & Tests):** Unified demo seed manifest (`OfflineDemoModeIntegrationTest.kt:323` updated in same commit), stateful `DemoGatewayBackend` (canonical `SESSION_INFO`, remove `scope="archived"`), full Robolectric/Compose/migration test coverage.
5. **Phase 2 (After `hermes-inbox` v2.8):** Archive-header-only auto-archive card (`GET /api/settings/auto-archive`, read-only + `"Change on web"` while `hi_*` POST is `403`, env-locked `409` notice), live sync check for `woke_at`/`read_at`/`auto_archive_exempt` and optional `views.unread_cron_jobs`.

---

## 5. Verification Tests & Host Memory Guard

- **Extend:** `HermesInboxDatabaseTest.kt` (`MIGRATION_8_9` on real v8 DB across both SQLite drivers + FTS4 search + `observeUnreadCountsByProfile`), `HermesInboxNetworkAndCryptoTest.kt` (no `capabilities`, `auto_archive`, bulk snooze JSON), `DemoNetworkIsolationTest.kt`, `HermesInboxRepositoryAndViewModelTest.kt` (concurrent `syncNow` + bulk race, HTTP-400 fallback before drop, grouping, settle-older, `InboxUndoBatch`, wake ranking; note `:1416` is undo-state tracking, not snackbar duration), `InboxReaderAndHtmlSecurityTest.kt` (5 presets at 9:00 AM + DST/Monday + badge), `InboxBindingsRememberTest.kt`, `R6HardeningTest.kt`, `Wave4RoutinesAndKanbanTest.kt`, `OfflineDemoModeIntegrationTest.kt` (`:323`).
- **Host Memory Guard (run sequentially, never concurrently):**
  1. `./gradlew --no-daemon --max-workers=1 -Dorg.gradle.parallel=false :core:database:testDebugUnitTest`
  2. `./gradlew --no-daemon --max-workers=1 -Dorg.gradle.parallel=false :core:protocol:testDebugUnitTest`
  3. `./gradlew --no-daemon --max-workers=1 -Dorg.gradle.parallel=false :core:network:testDebugUnitTest`
  4. `./gradlew --no-daemon --max-workers=1 -Dorg.gradle.parallel=false :app:testFossDebugUnitTest --tests "app.pixelmark.hylo.ui.inbox.*" --tests "app.pixelmark.hylo.ui.routines.*" --tests "app.pixelmark.hylo.demo.*" --tests "app.pixelmark.hylo.R6HardeningTest"`
  5. `./gradlew --stop` immediately after.
- **Explicit Cuts:** `capabilities` array, `supportsWokeAt`, `NotificationControlPlanePane` auto-archive mirror, `inboxSettleOlderOnOpen`, per-machine group/sort prefs, Built-in Gateway local-only snooze & client auto-archive, drag-reorder chips, `BY_PROFILE` sort, `_lineage_*` DTOs.
