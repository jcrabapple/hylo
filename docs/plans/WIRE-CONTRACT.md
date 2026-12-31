# Shared Wire Contract: Hermes Inbox v2.8 ↔ Hylo (Reconciled)

Status: **FINAL RECONCILED CONTRACT (planning only — no code written)**
Rule: **Strictly additive.** Existing `hermes-inbox` v2.7 clients (`hermes-inbox-android`, older Hylo builds) and `tests/test_v4.py:202,214` MUST keep working unchanged.

## 1. Item Payload Additions (additive on `/api/items`, `/api/items/<id>`, `/api/sync`)

| Field | SQLite (`items`) | Type / Default | Semantics |
|---|---|---|---|
| `woke_at` | `woke_at REAL` | `number \| null` | Epoch set when an expired snooze naturally wakes (`read=0`, `auto_archive_exempt=1`). Cleared on read, archive, re-snooze, or `upsert_item(reopen=True)`. Never mutated on manual unsnooze. |
| `read_at` | `read_at REAL` | `number \| null` | Epoch set on `read: 0 → 1`; cleared on `1 → 0`. **No migration backfill UPDATE** (avoids `items_rev_au` / `sync_seq` storm). Auto-archive falls back to `COALESCE(read_at, touch_at, ts)`. |
| `auto_archive_exempt` | `auto_archive_exempt INTEGER NOT NULL DEFAULT 0` | `0 \| 1` | Set to `1` on manual unarchive (`1 → 0`), manual unsnooze, and natural snooze wake. Reset to `0` on `upsert_item(reopen=True)`. |

All three columns MUST be added with `ALTER TABLE` and **zero** backfill `UPDATE` statements. `items_rev_au` fires on every row update when `new.rev IS old.rev`, so every write endpoint MUST include idempotency predicates (e.g. `AND read=0`, `AND archived=0`).

## 2. Groupable & Settle-able Sources (v1)

- **Pinned to `source = 'cron'` ONLY** in v1 on both server and Hylo.
- *Why:* `deliveries.py:175-189` slug-collides unrelated ad-hoc `delivery` items >60 chars onto `group_key = "reports"` / `"digests"`. `scheduler`, `kanban`, `artifact`, `note`, `delegation`, `process` are never grouped.
- Revisit `delivery` only after `deliveries.py` guarantees unique per-job `group_key`.

## 3. List / Grouping / Sort Query Params (`GET /api/items`)

- `grouped=0|1` (boolean; replaces `group_by=none|job`).
- `sort=newest|oldest` (`sort=profile` deferred in v1).
- Effective rank expression (matches `idx_items_eff_rank`): `MAX(ts, COALESCE(woke_at, 0.0))` — never embed `strftime('%s','now')` inside the sort/index expression.
- When `grouped=1`, response rows carry additive group metadata (`group_count`, `group_older_unread`, `group_has_more`).
- Additive optional `profile_unread` map (view/filter-scoped unread counts per profile; omitted on `archive`/`snoozed`).
- Keyset pagination cursor `before=<eff_ts>:<id>` (matches `sort` direction). Note: inside `grouped=1` window CTE on SQLite 3.53.1, the outer `before=` filter scans the window output rather than covering `idx_items_eff_rank` (acceptable at personal inbox scale).

## 4. `POST /api/items/<id>` (Settle-Older + Snooze Validation)

- When `settle_older` is omitted or `false`: response MUST remain exact **`{"ok": true}`** (preserves `tests/test_v4.py:202,214`).
- When `settle_older: true`: atomically mark strictly older matching runs read:
  - Always requires: `source='cron' AND group_key=? AND profile=? AND archived=0 AND read=0 AND (snoozed_until IS NULL OR snoozed_until <= ?) AND (ts < ? OR (ts = ? AND id < ?))`.
  - Respects optional active-view guards: `settle_noise` (`false` default → `AND noise=0`), `settle_view` (`"attention"` → `AND attention=1`).
  - Returns `{"ok": true, "settled": N, "settled_ids": [...]}`.
- **Hylo v1 note:** Uses client-side `KIND_BULK_ACTION` (`action="read"`, explicit IDs) with matching strict-older + snooze guards so it works identically offline and against v2.7 servers without double-mutating.
- **Snooze validation:** `snoozed_until` must be finite (`math.isfinite`) and strictly `> time.time()` (returns HTTP `400` otherwise). Archiving clears `snoozed_until = NULL`. `VIEW_SQL["snoozed"]` includes `archived = 0`.

## 5. `POST /api/bulk`

- Actions: `"read" | "unread" | "archive" | "unarchive" | "snooze" | "unsnooze"`.
- `"snooze"` requires finite future `snoozed_until` (HTTP `400` otherwise; mobile outbox MUST handle `400` downgrade/drop inside `replaySingleMutation` *before* `PERMANENT_CLIENT_ERROR_CODES` deletes it).
- Optional `"return_undo": true` returns prior per-item state snapshots (`undo: [{id, read, archived, snoozed_until}]`, capped at 5000 rows) for lossless 8-second Undo on unloaded/mixed selections.

## 6. Auto-Archive Settings (`GET` / `POST /api/settings/auto-archive`)

- Canonical field name: **`days`** (integer, `0` = off, allowed UI values `0 | 3 | 7 | 14 | 30`, API validates `0..365`).
- Env override: `HERMES_INBOX_AUTO_ARCHIVE_DAYS` acts as a **hard override** (`locked: true`; `POST` returns HTTP `409`).
- `GET` response: `{"days": int, "locked": bool, "source": "env"|"db"|"default"}` (allowed for master, cookie, and paired `hi_*` device tokens).
- `POST` body: `{"days": int, "run_now": bool}` → returns `{"ok": true, "days": int, "locked": bool, "archived": int}` (no 5000-ID array).
- **Auth in v1:** `POST /api/settings/auto-archive` returns **`403` to paired device tokens (`hi_*`)** (matching `/api/prune` and `/api/reindex`). Hylo displays read-only status + `"Change on web"` hint until/unless `hi_*` writes are enabled.
- Sweep runs hourly **after** `App.prune()` so quiet rows due for deletion aren't archived-then-deleted.
- Sweep predicate: `archived=0 AND read=1 AND starred=0 AND noise=0 AND auto_archive_exempt=0 AND (snoozed_until IS NULL OR snoozed_until <= now) AND COALESCE(read_at, touch_at, ts) < now - days*86400`.

## 7. `GET /api/summary` Additions (No `capabilities` Array)

- `views.inbox_groups` (active unread cron groups + ungrouped active unread items) and `views.unread_cron_jobs`.
- `profiles`: global `{<name>: {total, unread, unread_groups, attention}}`.
- `auto_archive`: `{"days": int, "locked": bool}`.
- **No invented `capabilities` array anywhere** (including `DemoInboxBackend`). Clients detect support by presence (`auto_archive.days != null`, non-null `woke_at`, HTTP-400 probe for bulk snooze).

## 8. Shared Snooze Presets

- 5 presets at **9:00 AM local time** + clear:
  1. `In 1 hour`
  2. `In 3 hours`
  3. `Tomorrow 9:00 AM`
  4. `In 3 days 9:00 AM`
  5. `Next Monday 9:00 AM` (strictly next week's Monday even if tapped Monday 08:59)
  - Clear label: `Bring back now` (web) / `Clear snooze` (Hylo) — per-surface copy allowed.
  - Drop `In a week`.
