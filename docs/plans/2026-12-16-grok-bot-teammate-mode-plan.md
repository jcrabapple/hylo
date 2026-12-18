# Hylo Teammate Mode (Grok-Bot Parity on Hermes Agent) — Implementation Plan

*Created: 2026-12-16*  
*Updated: 2026-12-17 (Updated after `v1.6.0` release and post-release One UI widget polish `c2bd196` / `cb4c39b`)*
*Status: Phases 1, 2, 3A, 4, 5 + Bot-First Mode, Chat Settings & Nous Portal Shipped (`v1.3.0`-`v1.6.0`); Phase 3B, Wave 6 Voice & Optional Phase 5B Push Bridge Deferred*
*Target Repos: `~/projects/Hylo` (`us.snakepit.hylo`, `github.com/jcrabapple/hylo`, Android Kotlin/Compose, 7 modules, Room v5) + Hermes Gateway Webapp (`hermes webapp` / `hermes gateway`)*

---

## 0. Current Progress & Remaining Roadmap (as of `v1.6.0` + post-release widget polish)

### Completed in `v1.3.0`
- **Phase 1 — Persistent Teammate Threads & Routine Inbox Routing (`Chats` + `Agents`):**
  - Upgraded Room schema to v4 (`MIGRATION_3_4` adding `canonicalSessionId`, `canonicalSessionTitle`, `canonicalSessionLastActiveMs`, `botTitle`, and pre-wired `pinnedBoardId` on `AgentProfileEntity`).
  - Enabled `ProfilesListParams(includeSessions = true)` in `GatewaySessionEngine`, extracted `CanonicalTeammateCoordinator`, added the compact `TEAMMATES` strip in `ChatsHubScreen`, quick DM triggers in `AgentSwitcherSheet`, and `RoutineDeliveriesHeaderStrip` + `inbox.read` in `ChatThreadScreen`.
  - Simplified `ChatsHubScreen` chrome to a single primary FAB and shortened bulk pruning to `Clean (N)`.
- **Phase 2 — Live Browser Peek & "Take Control" Handoff (`Chats` + `Host > Runtime`):**
  - Added `browser.handoff` server request handling in `ServerRequestsModels` / `GatewaySessionEngine`, ticket-authenticated `BrowserStreamClient` + `BrowserCoordinateMapper`, `FLAG_SECURE`-hardened interactive `LiveBrowserSheet` modal, `BrowserHandoffCard` in `ServerRequestDeck`, and `Host > Runtime > Browsers` session peek/take-control/close controls.
- **Phase 3A — Unified Event-Driven Routines & Webhook/Mail Triggers (`Routines`):**
  - Added `/api/triggers/*` REST integration and `triggers.changed` WebSocket refresh alongside cron jobs, `All | Scheduled | Events` filter chips inside `Routines`, `EventTriggersSheet` create/edit/dry-run/delivery-history views, and `FLAG_SECURE` signing-secret reveal/rotation.
- **Studio, Routines, Kanban & Decoding Polish:**
  - Renamed Capabilities to `Tools` with M3 `FilterChip` sub-tabs (`Skills`, `Toolsets`, `Plugins`, `MCP`), upgraded `Models` routing studio and `Routines`/`Kanban` ergonomics (column-jump chips, Markdown Read View), and hardened Kanban JSON decoding (`FlexibleJsonSerializers`, `coerceInputValues = true`, ProGuard rules).

### Completed in `v1.4.0` (Shipped Alongside Teammate Mode)
- **At-a-Glance Active Agent Visibility:**
  - Added a persistent active agent subtitle indicator in top bars (`StudioDeckShell`), pinned the active teammate chip first in the `ChatsHubScreen` `TEAMMATES` strip, and rendered the active agent's emblem and host context on the empty `ChatsHubScreen` stage (`TeammateGroundworkTest`, `StudioDeckShellTest`).
- **Host Control Plane Polish:**
  - Hid dotfiles by default in `Host > Workspace > Files` with a `Show hidden` toggle; upgraded `Host > Runtime > Memory` with `All | Memory | Skills` kind filters, formatted counts, and an inline live Curator output panel; improved `Host > Config` acronym formatting (`LSP`, `MoA`) and recategorized `Other` entries; refined `Host > Ops` analytics with formatted counts, singular/plural fixes, expandable `Top Tools`, active host details, and confirmation dialogs before switching update channels (`HostControlPolishTest`).
- **Bot Mode & Classic Mode (Official Hermes Parity — Phase 1):**
  - Upgraded Room schema to v5 (`MIGRATION_4_5` adding `isPinnedInBotMode` and `isHiddenInBotMode` on `AgentProfileEntity` plus `cwd`, `workspace`, and `projectName` on `SessionSummaryEntity`).
  - Added `AppExperienceMode` (`CLASSIC` default, `BOT_FIRST`), `BotModeChatsContent` tree view showing bot profiles with recent sessions, collapse/pin/hide state, long-press bot action sheet (`New session`, `All sessions`, `View routines`, `Pin`/`Hide`), single-bot session drilldown, hidden-bots footer/sheet, and App Mode picker in `Host > Config > Settings` (`BotModeHubTest`).
- **Chat Settings & Per-Chat Display Controls (Official Hermes Parity — Phase 2):**
  - Added `ChatSettingsSubScreen` under `Host > Config > Settings > Chat` featuring **Standard** vs **Bubbles** preview cards, **Dismiss keyboard after sending**, **Workspace location** header subtitle toggle (`~` path collapse vs. project name), **Stream replies** toggle (holding in-flight prose behind a `"Writing reply..."` pill until finished when off), **In New Chats** defaults (**Tool calls**, **Thinking**, **Fold finished turns**, **Link previews**, **Memory updates**), **Open links in Hylo** (Chrome Custom Tabs via `ChatUrlOpener` with browser fallback), and Group Room **Activity emoji** (`resolveRoomActivityEmoji`).
  - Added per-chat **Chat display** bottom sheet in active chats' top-right avatar overflow menu with 200-entry capped DataStore persistence (`ChatDisplayOverrides`) and **Reset to defaults** (`ChatSettingsPhase2Test`, `HyloDatabaseTest`).

### Completed in `v1.5.0`
- **Phase 4 — Deterministic Standing Approval Rules ("Auto Review") & Cross-Bot Pings:**
  - Added `approval_rules_v1` support (`/api/profiles/{name}/approval-rules`, `/compile`, `/simulate`), `ApprovalCard` armed-`Always` rule-scope preview, `Agents > [Profile] > Guardrails` (`ApprovalRulesSheet`), and teammate-branded `agent.ping` tool pill in `ChatThreadScreen`.
- **Specific Routine vs. Live-Chat Notification Controls & Bot Mode Polish:**
  - Per-routine notification mode/approval overrides (`NotificationSettingsSubScreen`), bot-mode header and interactive mode guide (`ChatModeGuideSheet`), and security/resilience hardening (`WindowSecureGuard`, `full_backup_content.xml`).
- **Sign in with Nous Portal (Hermes Cloud Agents & Subscription Models):**
  - First-class **"Sign in with Nous Portal"** onboarding and **Manage Hosts** flow (RFC 8628 device code + PKCE fallback, Android Keystore token storage), cloud agent auto-discovery/wake, RFC 8693 machine pass exchange, and Nous subscription model / quota visibility.

### Completed in `v1.6.0` (`19f5e13`, GitHub Release live)
- **Phase 5 — Pinned Living Boards, Android 16 Presence & Home Widgets (`:core:genui` + `:app/system`, 367/367 tests across 7 modules, 0 lint errors, signed 18 MB release APK):**
  - **5A Foundation (`30b7311`):** WorkManager `2.10.1` catalog wiring, `GenUiLivingBoardRegistry` pinned scopes (`pinned::profile::<name>`, `pinned::today`), pure-Kotlin `LivingBriefWidgetSnapshot` extractor, `HyloPreferencesRepository` Phase 5 prefs (`pinnedTodayBoardId`, `pinnedTodayBoardProfile`, `cachedLivingBriefJson`, `keepTeammateAlertsLiveEnabled`, `backgroundPeriodicSyncEnabled`), optional `PUT /api/profiles/{name}/pinned-board` sync with graceful `404`/`405`/`501`/`-32601` fallback, and constant-time `EXTRA_INTERNAL_TOKEN` signed intents (`openBrowserHandoffIntent`, `openTeammateIntent`, `openBoardIntent`, `openAndroid16SystemIntent`).
  - **5B Pinned Boards UI (`571153b`):** `PinnedBoardsManager` persistence + snapshot cache, `GenUiBoardHost` `"Pin to Teammate"` / `"Pin to Today"` / `"Unpin"` overflow controls, single-surface `ActiveAgentHeroCard` Living Board drawer, `ChatsHub` Today pill/icon button and bottom sheet in Classic and Bot Mode, `cron.changed`/`sessions.changed` in-place refresh, and `routePhaseFiveAction` deep-link routing.
  - **5C Presence, Tier 5A Sync/Keep-Alive & Home Widgets (`68ca3ca`):** `LiveTurnStage.BROWSER_HANDOFF` progress + zero-action signed tap-to-open browser handoff alerts; `HyloBackgroundSyncWorker` + `HyloBackgroundSyncScheduler` (15-min WorkManager periodic sync with `NetworkType.CONNECTED`); opt-in `HyloTeammateKeepAliveService` (`foregroundServiceType="dataSync"`) with immediate start/stop reconciliation in **Android 16 System > BACKGROUND RELIABILITY**; 48dp M3E XML `RemoteViews` **Teammates Quick-DM** and **Living Brief** widgets with WCAG-verified Light/Dark/Material You tokens and **HOME SCREEN** pin rows.
  - **Review & Critique Fix Round (`dcac37e`, `P5-REVIEW-R2` APPROVED, `P5-CRITIQUE-R2` HOLDS 0/0/0):** Added `isTodayBoard` persistence on fallback teammate Living Brief snapshots, 48dp `SnackbarHost` `"Open"` discovery snackbars, offline unread cache preservation, keep-alive start-failure preference rollback, handoff state carry-over across live updates, single-flight pinned-board refresh, single-surface hero drawer, and widget `minHeight`/`minResizeHeight` & odd-count symmetry fixes.

### Post-`v1.6.0` Widget Polish (on local `main`, pending push / `v1.6.1`)
- **One UI / API 31+ Widget Corners (`c2bd196`):** Added `drawable-v31/widget_m3e_surface.xml` using `@android:dimen/system_app_widget_background_radius`, removed the clipped outer stroke, and enabled `clipToOutline="true"` (`tools:targetApi="s"`) on all 4 widget roots.
- **Teammates 4x2 Grid Balance (`cb4c39b`):** Weighted both 2x2 teammate rows to fill vertical height cleanly (`minHeight="48dp"` preserved) and changed default placement height to 4x2 (`targetCellHeight="2"`).

### Remaining Work
- **Immediate (`v1.6.1` polish, optional small cleanup):**
  - Push `c2bd196` and `cb4c39b` after confirming widget rendering on Galaxy S26 (and optionally cut `v1.6.1`).
  - Minor non-blocking `P5-REVIEW-R2` tidy-up: clear `cachedLivingBriefJson` immediately in `PinnedBoardsManager.unpinFromToday()` (or re-cache fallback teammate brief right away) instead of waiting for the next background worker sync.
- **Phase 3B (Deferred / Experimental) — Show-Once Browser Workflow Capture ("Teach Routine"):**
  - `browser_record_v1` semantic DOM/AX recorder with fail-closed password/OTP/PII scrubbing, `Record` controls in `LiveBrowserSheet`, and Draft `SKILL.md` review sheet.
- **Chat Settings Deferred Voice Controls (Wave 6 — Voice & Audio Stack):**
  - **Collapsed Voice Button** (`Voice message` / `Live voice`) and **Dictation** (`On this phone` / `Hermes`) once Hylo adds composer mic capture (`RECORD_AUDIO`), on-device STT, and Hermes `/api/audio/*` Live Voice streaming.
- **Phase 5B Background Push Wake Bridge (Optional Future):**
  - Self-hosted UnifiedPush / `ntfy` wake bridge for low-battery background alerts when the opt-in keep-alive foreground service is disabled.
- **Hermes Gateway Companion Extensions (optional):**
  - Verify/ship companion backend support (`browser_handoff_v1`, `browser_stream_v1`, `event_triggers_v1`, optional `teammate_cron_delivery_v1`, `approval_rules_v1`, `agent_ping_v1`, `PUT /api/profiles/{name}/pinned-board`, `browser_record_v1`) while keeping Hylo gracefully degraded on stock gateways.

---

## 1. Goal, Design Principle & Scope

Bring Grok Bot's signature user experience—persistent AI teammates, live browser takeover, event-driven routines, plain-English approval guardrails, cross-bot consultation, and glanceable living dashboards—into **Hylo** without bolting on a separate mode or duplicating Hermes infrastructure.

Hermes Agent and Hylo `v1.2.3` already ship ~75% of the required primitives:
- **Hermes Backend:** Isolated Profiles (`SOUL.md`, per-profile models/skills/credentials), canonical Bot Chat sessions (`profiles.list(include_sessions = true)` -> `canonical_session`, `bot_title`, `bot_mode_protocol`), Multi-Bot Group Rooms (`groups.*`), Kanban (`/api/plugins/kanban/*`), Cron & Blueprints (`/api/cron/*`), Execution Inbox (`inbox.list` / `inbox.read`), `browser_exec` + `browser_vault`, `server_requests` (`approval`, `clarify`, `sudo`, `secret`, `vault.*`), and `hermes-genui` Living Boards (`/api/plugins/hermes-genui/blocks/*`).
- **Hylo `v1.2.3`:** Four-hub adaptive Studio Deck (**Chats**, **Agents**, **Routines**, **Host**), Room v3 persistence, multiplexed `/api/ws` `GatewaySessionEngine` with selective `server_requests` + canonical `approval.respond`/`clarify.respond`, `:core:genui` native 39-block renderer, `ApprovalCard` 2-step arming guard, `FLAG_SECURE` `SecretVaultSheet`, and shipped Wave 5 Android 16 `Notification.ProgressStyle` Live Updates + Home Widgets (`HyloLiveUpdateManager`, `HyloWidgets`).

This plan maps Teammate Mode directly onto Hylo's existing four destinations, fixes key gaps discovered in the codebase, defines exact wire contracts for the minimal Hermes Gateway extensions, and enforces strict security, accessibility, and backward-compatibility guardrails.

### Non-Goals
- No separate "Teammate Mode" toggle or duplicate navigation shell.
- No unauthenticated endpoints, URL-query credentials, or LLM-as-runtime-judge approval bypasses.
- No breaking changes for stock Hermes Gateway hosts: every new gateway extension MUST degrade gracefully when absent (`runtime.describe.capabilities` feature negotiation + `-32601` / `404` fallback).

---

## 2. Codebase Grounding & Architectural Corrections

Auditing Hylo `v1.2.3` revealed five important realities that shape this plan:

1. **Do not invent `teammate_primary: true` session metadata.**  
   Hermes already tracks canonical per-profile sessions via `ProfileDescriptor.canonicalSession` (`ProfileCanonicalSession`) and `bot_title` in `HandshakeAndProfileModels.kt`, and `AgentsStudioViewModel.openCanonicalBotChat()` already resolves or creates them. Two current bugs hide them from `Chats Hub`:
   - `GatewaySessionEngine.kt` currently calls `profiles.list` with default `ProfilesListParams()` (`includeSessions = null`) instead of `ProfilesListParams(includeSessions = true)`, and `AgentProfileEntity` (Room v3) does not persist `canonicalSessionId` / `botTitle`.
   - `SessionCategoryClassifier.isBot()` (`ChatModels.kt`) actively filters `"Bot Chat"` sessions out of the default Chats Hub list (`ChatsHubViewModel.kt`).
2. **Do not pollute canonical LLM context with synthetic client-side cron turns.**  
   `CronRunRow.canOpenInChat` (`Wave4RoutinesModels.kt`) explicitly marks `cron_output:*` items as non-resumable via `session.resume`. Routine deliveries should surface via a merged/collapsible **Routine Deliveries** strip or synthetic timeline cards backed by `inbox.list` / `inbox.read` (zero gateway change), optionally upgraded to true server-persisted `display_kind: "cron_delivery"` entries via a `deliver: "teammate"` cron target.
3. **Wave 5 Android 16 Live Updates & Widgets are already shipped — extend them rather than rebuilding.**  
   `HyloLiveUpdateManager` already implements `Notification.ProgressStyle`, 500ms burst throttling, and actionable notifications. Its main gaps for Teammate Mode are (a) attributing events to `primaryMachine.activeProfileName` instead of the event's actual owning profile, (b) lacking `browser.handoff` and background-routine progress handling, and (c) Android Doze/process-freeze WebSocket reliability. `HyloWidgets` uses XML `RemoteViews` (cannot host Compose Canvas charts directly).
4. **`ApprovalCard` already has a 2-step armed `Always` control (`ServerRequestDeck.kt`).**  
   Rather than adding a redundant "Always allow similar" button, wire the existing armed `Always` flow to preview and persist a deterministic rule into `approval_rules.yaml`.
5. **Split Phase 3 into `3A` (Event Triggers) and `3B` (Show-Once Browser Recording) and sequence `Phase 4` before `3B`.**  
   Event Triggers + Deterministic Approval Rules deliver high daily reliability with bounded complexity; DOM-aware browser recording + PII scrubbing + `SKILL.md` synthesis is substantially higher risk and belongs after Phases 1, 2, 3A, and 4 are rock-solid.

---

## 3. Capability Mapping (Grok Bot -> Hermes + Hylo)

| Grok-Bot Concept | Existing Hermes Primitive | Existing Hylo Surface (`v1.2.3`) | Concrete Gap to Build |
| :--- | :--- | :--- | :--- |
| **Domain Teammates** | `profiles.list(include_sessions=true)` (`canonical_session`, `bot_title`), `/api/profiles/*`, `SOUL.md` | `Agents` Studio hero card (`openCanonicalBotChat`), `AgentPolygonAvatar`, HCT palettes | Room v4 `AgentProfileEntity` canonical fields; `GatewaySessionEngine` `includeSessions=true`; compact **Teammates** strip in `Chats Hub` |
| **Multi-Bot Handoffs** | `groups.*`, `/api/plugins/kanban/*`, `subagent.*`, `hermes-peer-agents` | `Agents > Rooms`, `Routines > Kanban`, `Host > Runtime > Subagents` | Bounded `agent.ping` tool (cycle/depth/timeout guarded) + rich teammate-ping tool pill in `ChatThreadScreen` |
| **Cloud Computer Takeover** | Persistent `browser_exec` sessions + `browser_vault` (`vault.*` server requests) | `Host > Runtime`, `ServerRequestDeck`, `FLAG_SECURE` `SecretVaultSheet` | `browser.handoff` `server_request` + ticket-auth CDP screencast WS `/api/browser/stream/{session}` + `FLAG_SECURE` `LiveBrowserSheet` + `Host > Runtime > Browsers` |
| **Event Triggers** | `webhook-subscriptions`, `agentmail`, `inbox.list` / `inbox.read` | `Routines` (`Cron`, `Blueprints`, `Inbox`, `Kanban`) | Unified **Event Trigger** router (HMAC-verified, prompt-injection-framed, rate-limited) + `All \| Schedule \| Events` filter inside `Routines` |
| **Standing Approval Rules** | `approval` (`command`/`access`/`network`), `allow_permanent`, `smart_denied`, `approval_mode` | `ApprovalCard` (2-step armed `Always`, `400ms` debounce, `4s` timeout) | Deterministic per-profile `approval_rules.yaml` + save-time plain-English rule compiler + `Agents > [Profile] > Guardrails` |
| **Living Pages** | `hermes-genui` (`/api/plugins/hermes-genui/blocks/*`, `today-page`, `dashboard`) | `:core:genui` (`GenUiBoardHost`, `GenUiBoardRepository`, `GenUiLivingBoardRegistry`) | Profile-pinned Living Boards (`pinned::profile::<name>` registry scope) on Teammate sheet/hero + `RemoteViews` KPI/Checklist & Teammates Home Widgets |
| **Show-Once Routines** | `/api/skills/*`, `browser_exec` | `Agents > Capabilities > Skills` (`SKILL.md` editor) | Deferred **Phase 3B**: CDP DOM/AX-tree semantic recorder with password/OTP scrubbing -> draft `SKILL.md` review sheet |

---

## 4. Cross-Cutting Architecture, Security & UX Invariants

Every phase MUST uphold these non-negotiable Hylo invariants:

### 4.1 Capability Negotiation & Backward Compatibility
- Hermes Gateway advertises new capabilities in `runtime.describe.capabilities` (and/or `client.capabilities`):
  - `browser_handoff_v1`, `browser_stream_v1`, `browser_record_v1`
  - `event_triggers_v1`
  - `approval_rules_v1`
  - `agent_ping_v1`
  - `teammate_cron_delivery_v1`
- Hylo advertises `browser.handoff` support in `client.hello.capabilities` so Hermes only routes live-browser takeover requests to capable clients.
- When connected to a stock Hermes Gateway without an extension:
  - Phase 1 still works 100% (uses existing `profiles.list(include_sessions = true)`, `session.create`/`resume`, `inbox.list`/`read`).
  - Phases 2–4 hide or gracefully explain unsupported host actions rather than crashing or emitting unhandled `404`/`-32601` errors.

### 4.2 Security & Privacy Guardrails
1. **Zero Credentials in URLs:** All new WebSockets (including `/api/browser/stream/{session}`) MUST mint a short-lived single-use ticket via `POST /api/auth/ws-ticket` and authenticate via `Sec-WebSocket-Protocol: hermes-gateway-v1, hermes-gateway-ticket.<ticket>`.
2. **Fail-Closed Transport:** Every new OkHttp/WebSocket builder MUST apply `.enforceCleartextEndpointSecurity(endpointSecurityValidator)`, `.followRedirects(false)`, and `.followSslRedirects(false)`.
3. **`FLAG_SECURE` & Zero Disk Retention:** `LiveBrowserSheet` MUST set `WindowManager.LayoutParams.FLAG_SECURE` on mount (restoring prior flag state in `DisposableEffect`), decode frames strictly in memory (never written to disk or Coil disk cache), wipe frame bitmaps on dismiss, and redact all relayed keystrokes/text from logs and `toString()`.
4. **Tier-0 Non-Overridable Approval Floor:** `sudo`, `secret`, `vault.*`, `smart_denied == true`, `risk in {"high","critical","destructive","danger"}`, and financial/destructive operations can NEVER be auto-allowed by `approval_rules.yaml` or one-tapped from Android notifications.
5. **Untrusted Event Input Isolation:** Inbound webhook/email trigger payloads MUST pass HMAC/signature validation (fail-closed) and enter the agent turn wrapped in explicit untrusted-data framing with bounded tool permissions and rate/budget caps.
6. **Signed Internal Intents:** Any new notification or widget deep link (e.g. `ACTION_OPEN_BROWSER_HANDOFF`, `ACTION_OPEN_TEAMMATE`, `ACTION_OPEN_BOARD`) MUST carry and validate `HyloSystemIntents.EXTRA_INTERNAL_TOKEN`.

### 4.3 Material 3 Expressive & Accessibility Invariants
- Keep `@ExperimentalMaterial3ExpressiveApi` strictly quarantined in `core/designsystem/.../ExpressivePrimitives.kt`.
- **Expressiveness Budget (`ChatsHubScreen`):** Do not stack 5 competing header strips above the session list on compact phones (`320–412dp`). The Teammates strip must stay compact (`<= 76dp` height, single horizontal `LazyRow` of circular/polygon avatars + 1-line labels + subtle status dot) and collapse smoothly when searching or in multi-select mode.
- **Touch Targets & Contrast:** All interactive controls `>= 48.dp` (`HyloMotion.MinimumTouchTarget`); use `HyloShapeTokens` (no hardcoded corner radii); pass WCAG contrast gates across Light, Dark, and AMOLED Pure-Black (`HyloPaletteContrastTest`); respect `Calmer Motion` and `ANIMATOR_DURATION_SCALE == 0f`.
- **State Retention & TalkBack:** Use `rememberSaveable` (or ViewModel state) for all new form/editor sheets so configuration changes never drop user drafts; add `Role`, `selected`, `stateDescription`, `liveRegion`, and `CustomAccessibilityAction` semantics on every new interactive surface.

### 4.4 Host Build & Verification Gates (Serialized)
Every phase lands with unit tests, Robolectric Compose tests, and clean lint across all 7 modules:
```bash
export JAVA_HOME="$HOME/.jdks/ms-21.0.9" ANDROID_HOME="$HOME/Android/Sdk"
./gradlew :core:protocol:test :core:database:testDebugUnitTest :core:designsystem:testDebugUnitTest :core:genui:testDebugUnitTest :core:network:testDebugUnitTest :core:security:testDebugUnitTest :app:testDebugUnitTest --no-daemon --max-workers=1 -Dorg.gradle.parallel=false
./gradlew :app:assembleDebug --no-daemon --max-workers=1 -Dorg.gradle.parallel=false
./gradlew :app:lintDebug --no-daemon --max-workers=1 -Dorg.gradle.parallel=false
./gradlew --stop
```

---

## 5. Phased Implementation Plan

### Phase 1: Persistent Teammate Threads & Routine Inbox Routing (`Chats` + `Agents`) [DONE — `v1.3.0`]
**Objective:** Make every Hermes profile feel like an always-on coworker you DM in one tap, with background routine outputs visible in context—**working immediately against stock Hermes Gateway (`0` mandatory backend changes)**.

#### 1.1 Database Migration (`:core:database` — Room v3 -> v4)
- **Files:** `AgentProfileEntity.kt`, `AgentProfileDao.kt`, `HyloDatabase.kt`, `core/database/schemas/.../4.json`, `HyloDatabaseTest.kt`.
- Add nullable columns to `agent_profiles` via `MIGRATION_3_4`:
  - `canonicalSessionId: String? = null`
  - `canonicalSessionTitle: String? = null`
  - `canonicalSessionLastActiveMs: Long? = null`
  - `botTitle: String? = null`
  - `pinnedBoardId: String? = null` *(pre-wired for Phase 5 to avoid a second migration)*
- Update `AgentProfileEntity.fromProtocolDescriptor(...)` to populate `canonicalSessionId = descriptor.canonicalSession?.resolvedId?.ifBlank { null } ?: descriptor.canonicalSession?.id?.ifBlank { null }`, `canonicalSessionTitle`, `canonicalSessionLastActiveMs`, and `botTitle`.
- Update `AgentProfileDao.replaceForMachine(...)` so host refreshes preserve local `seedColorArgb`, `shapeId`, and `pinnedBoardId` (while updating canonical session fields when present, or preserving cached `canonicalSessionId` if a refresh omitted `includeSessions`).

#### 1.2 Handshake & Shared Teammate Resolution (`:core:network` + `:app`)
- **Files:** `GatewaySessionEngine.kt`, new `CanonicalTeammateRepository.kt` (or shared domain coordinator in `:app`), `AgentsStudioViewModel.kt`, `ChatsHubViewModel.kt`.
- In `GatewaySessionEngine.kt` (~line 941): change `ProfilesListParams()` -> `ProfilesListParams(includeSessions = true)` so every connect/reconnect hydrates every profile's canonical session into Room automatically.
- Refresh `profiles.list(include_sessions = true)` (debounced) when `GatewayEvent.SessionsChanged` touches a profile whose canonical session is missing or updated.
- Extract `openCanonicalBotChat(...)` logic from `AgentsStudioViewModel` into a shared `CanonicalTeammateCoordinator`:
  1. Look up `AgentProfileEntity.canonicalSessionId` (or fetch fresh `profiles.list(include_sessions = true)` if null).
  2. If present, switch active profile (`machineDao.updateActiveProfile`) and open/resume that session (`session.resume(omit_messages = true)` + `session.transcript(order = "latest")`).
  3. If absent, create via `session.create(profile = ..., source = "gui", title = profile.botTitle.ifBlank { "Bot Chat" })`, persist the new `canonicalSessionId` in Room, and open it.

#### 1.3 Chats Hub Teammates Strip (`:app/ui/chat`)
- **Files:** `ChatModels.kt`, `ChatsHubViewModel.kt`, `ChatsHubScreen.kt`.
- Add `teammates: List<TeammateChipState>` to `ChatsHubUiState`:
  - `profile: AgentProfileEntity`
  - `canonicalSessionId: String?`
  - `isRunning: Boolean` (true if canonical session or any active session for that profile is running)
  - `unreadInboxCount: Int` (aggregated from `inbox.list(profile)` per profile when connected)
  - `pendingAttentionCount: Int` (count of `pendingServerRequests` targeting that profile)
  - `lastActiveEpochMs: Long?`
- Render a compact **Teammates** `LazyRow` (`ChatTestTags.CHATS_TEAMMATES_STRIP`) in `ChatsHubScreen` above `PINNED` (hidden during search or multi-select mode):
  - Each item is a `>= 48dp` accessible target with `AgentPolygonAvatar` (tinted in the profile's HCT seed color), single-line `displayName`, animated running ring/dot (respecting `Calmer Motion`), and tonal unread/attention count badge.
  - Tap opens/resumes the teammate's canonical DM thread in one tap.
  - Long-press (plus `CustomAccessibilityAction` for TalkBack) opens quick actions: **Open DM**, **New separate chat with @profile**, **Edit profile in Agents**.
- **Fix `SessionCategoryClassifier` friction:** Keep one-off automated/channel sessions filtered out of the flat list by default, while letting a profile's canonical DM thread be surfaced cleanly via the Teammates strip (and optionally wire the existing unused `CHATS_FILTER_BOTS` chip or remove dead state if Teammates strip replaces it).

#### 1.4 Routine Deliveries in Teammate Threads (`:app/ui/chat`)
- **Files:** `ChatModels.kt`, `ChatThreadViewModel.kt`, `ChatThreadScreen.kt`.
- When `ChatThreadViewModel` opens a profile's canonical session (`activeSessionId == profile.canonicalSessionId`):
  - Query `inbox.list(profile = profileName, limit = 20)` on open and on `GatewayEvent.CronChanged`.
  - Render a clean, collapsible **"Routine Deliveries"** strip/cards (`ChatTestTags.CHAT_ROUTINE_DELIVERIES_STRIP`) surfacing unread & recent `InboxItem`s for that teammate without mutating the LLM's conversation history:
    - Shows routine name (`jobName`), timestamp, 2-line preview, unread dot, and running indicator.
    - Tapping an item calls `inbox.read(profile, sessionId, read = true)` and either navigates to the full cron run session (when resumable, i.e., not `cron_output:*`) or opens a lightweight **Run Output Sheet** showing the full preview/output.
    - Includes a quick **"Mark all read"** action.
- **Optional Thin Hermes Gateway Enhancement (`teammate_cron_delivery_v1`):**
  - Add `"teammate"` (canonical session) to `/api/cron/delivery-targets` so scheduled routines can opt into appending a structured `display_kind: "cron_delivery"` summary message (`display_metadata: { job_id, run_session_id, status, preview }`) directly into the profile's canonical transcript, synced across desktop & Hylo.

#### 1.5 Phase 1 Verification Gate
- Room migration test (`MIGRATION_3_4` preserving `seedColorArgb`/`shapeId` and populating `canonicalSessionId`).
- Unit tests for `GatewaySessionEngine` sending `include_sessions = true` and `CanonicalTeammateCoordinator` reusing vs. creating canonical sessions.
- Robolectric Compose tests for `ChatsHubScreen` Teammates strip (tap to resume, running/unread badges, hidden during search, TalkBack labels) and `ChatThreadScreen` Routine Deliveries strip + `inbox.read` resolution.

---

### Phase 2: Live Browser Peek & "Take Control" Handoff (`Chats` + `Host > Runtime`) [DONE — `v1.3.0`]
**Objective:** Deliver Grok Bot's signature "hand you the computer" flow when an agent hits an interactive login, SSO flow, 2FA challenge, or visual verification—securely, with usable mobile ergonomics.

> **Honest Technical Boundary (Passkeys / WebAuthn):**  
> Remote headless Chromium running on the Hermes host **cannot** directly invoke Android's local Credential Manager / FIDO2 passkey authenticator over CDP screenshot streaming. During a takeover on Hylo, users complete sign-in via password + TOTP/SMS/push 2FA (assisted by Hermes's existing `browser_vault` / `vault.code` / `vault.save_login` flows) or external approval prompts. Local-device passkey bridging is explicitly out of scope for Phase 2.

#### 2.1 Thin Hermes Gateway Contract (`browser_handoff_v1`, `browser_stream_v1`)
1. **Persistent Named Browser Sessions:**
   - Keep `browser_exec` sessions scoped per profile (`session = "profile-<name>"`, opt-in isolated user-data-dir) so cookies/auth survive across turns without leaking between profiles.
2. **REST Discovery & Control (`/api/browser/*`):**
   - `GET /api/browser/sessions?profile=<name|all>` -> `{ sessions: [{ session_id, profile, url, title, viewport_width, viewport_height, status, idle_s, handoff_pending }] }`
   - `POST /api/browser/sessions/{session_id}/close` -> closes idle/stuck browser session cleanly.
3. **Server Request (`browser.handoff`):**
   - Sent over `/api/ws` as a JSON-RPC 2.0 `ServerRequestFrame` (and included in `open_requests` on reconnect):
     ```json
     {
       "method": "browser.handoff",
       "params": {
         "session_id": "sess-123",
         "browser_session_id": "profile-research",
         "profile": "research",
         "reason": "SSO sign-in required on internal portal",
         "category": "auth",
         "url": "https://portal.example.com/login",
         "origin": "https://portal.example.com",
         "viewport_width": 1280,
         "viewport_height": 800,
         "expires_at_epoch_s": 1797425500
       }
     }
     ```
   - Resolution payload returned via JSON-RPC response when user taps **Hand Back to Bot** or **Cancel**:
     ```json
     { "outcome": "completed", "note": "Signed in", "save_to_vault": false }
     ```
     (`outcome`: `"completed"` | `"cancelled"` | `"timed_out"`).
   - Multi-client settlement: resolving on any client emits `request.cancel` to all other connected clients so stale sheets dismiss automatically.
4. **Bidirectional Screencast & Input WebSocket (`/api/browser/stream/{browser_session_id}`):**
   - **Auth:** Identical to `/api/ws` (`POST /api/auth/ws-ticket` -> `Sec-WebSocket-Protocol: hermes-gateway-v1, hermes-gateway-ticket.<ticket>`). Zero credentials in URL.
   - **Server -> Client frames (CDP `Page.startScreencast`, NOT polling `captureScreenshot`):**
     - Binary frame (header byte `0x01` + 4-byte `frame_id` + JPEG/WebP bytes) OR JSON metadata frame `{ type: "meta", url, title, is_secure, viewport_w, viewport_h, can_go_back, can_go_forward, focused_input_type }`.
     - Server pauses sending new frames until client sends `{ type: "ack", frame_id }` (automatic network backpressure, zero buffer bloat on cellular).
     - `focused_input_type` (`"text" | "password" | "email" | "number" | "none"`) lets Hylo automatically select appropriate Android IME keyboard type (`KeyboardType.Password` with autofill/suggestions disabled when `"password"`!).
   - **Client -> Server input messages:**
     - `{ type: "tap", x_norm, y_norm, button: "left"|"right", click_count: 1|2 }` (server maps normalized `[0.0..1.0]` coordinates to CSS viewport pixels `(x, y)` -> CDP `Input.dispatchMouseEvent`).
     - `{ type: "scroll", x_norm, y_norm, delta_x, delta_y }` -> CDP `Input.dispatchMouseEvent(mouseWheel)`.
     - `{ type: "text", value }` -> CDP `Input.insertText` (never logged server-side or client-side!).
     - `{ type: "key", key: "Enter"|"Tab"|"Backspace"|"Escape"|"ArrowUp"|"ArrowDown" }` -> CDP `Input.dispatchKeyEvent`.
     - `{ type: "nav", action: "back"|"forward"|"reload" }` (note: arbitrary URL entry disabled by default during `browser.handoff` to prevent navigation hijack; allowed only in explicit `Host > Runtime > Browsers` control mode).
     - `{ type: "viewport", width, height, mobile }` (optional mobile-width toggle).
     - `{ type: "mode", interactive: true|false }` (passive watch vs. active control lock; rejects concurrent second controller with explicit `"Controlled by another device"` banner).

#### 2.2 Hylo Protocol & Network Layer (`:core:protocol` + `:core:network`)
- **Files:** `ServerRequestsModels.kt`, `BrowserStreamModels.kt` (new), `GatewaySessionEngine.kt`, `BrowserStreamClient.kt` (new), `HermesGatewayWave4HostRestExtensions.kt`.
- Add `ServerRequestMethods.BROWSER_HANDOFF = "browser.handoff"` and `ServerRequestPayload.BrowserHandoff(params: BrowserHandoffRequestParams)` to `ServerRequestsModels.kt` and `GatewaySessionEngine.kt` (updating `SUPPORTED_WAVE2_METHODS` -> `SUPPORTED_SERVER_REQUEST_METHODS`).
- Build `BrowserStreamClient`:
  - Uses Hylo's hardened `OkHttpClient` with `enforceCleartextEndpointSecurity(endpointSecurityValidator)` and `followRedirects(false)`.
  - Mints WS ticket via `restClient.mintWsTicket(...)` and connects with `buildSubprotocolHeaderValue(ticket)`.
  - Decodes JPEG/WebP frames off the main thread (`Dispatchers.Default`), exposes latest `ImageBitmap` + `BrowserViewportMeta` via `StateFlow`, sends `ack` immediately after decode, and zeroes/recycles bitmaps on close.
  - Strictly redacts `text` frames in all exceptions/logs.

#### 2.3 Hylo UI: `BrowserHandoffCard`, `LiveBrowserSheet` & `Host > Runtime > Browsers` (`:app`)
- **Files:** `ServerRequestDeck.kt`, `LiveBrowserSheet.kt` (new), `ChatThreadViewModel.kt`, `ChatsHubViewModel.kt`, `HyloLiveUpdateManager.kt`, `HostControlModels.kt`, `HostControlViewModel.kt`, `RuntimeAndMemoryPane.kt`.
- **In-Chat `ServerRequestDeck` & Chats Hub `Needs Attention`:**
  - `BrowserHandoffCard` displays teammate avatar, prominent origin (`https://portal.example.com`), reason, remaining timeout countdown, and a primary **Take Control** CTA (1 tap to open the `FLAG_SECURE` sheet) + **Cancel** action.
  - Appears in `ChatsHubScreen`'s `Needs Attention` banner (`badgeLabel = "BROWSER"`, `isHighRisk = true`) and posts a high-priority tap-to-open notification in `HyloLiveUpdateManager` (`CHANNEL_APPROVALS`, zero one-tap notification actions).
- **Fullscreen `FLAG_SECURE` `LiveBrowserSheet`:**
  - Applies `FLAG_SECURE` via `DisposableEffect` on `Activity.window` + `statusBarsPadding()` / `navigationBarsPadding()` (avoiding UX review `C4` inset bug).
  - **Top Security Bar:** Lock/warning TLS indicator + hostname/origin, read-only URL pill, remaining handoff timer pill, **Back / Forward / Reload** (`48dp` targets), and **Fit / Mobile** viewport toggle.
  - **Interactive Canvas:**
    - Supports **pinch-to-zoom (`1x..4x`) and pan** (`detectTransformGestures`) so desktop `1280×800` pages are genuinely tappable on a phone, translating transformed screen taps accurately back to normalized `[0..1]` image coordinates with a brief tactile ripple dot.
    - Supports portrait and landscape orientation cleanly without losing stream connection (session owned by ViewModel/client, not composable `remember`).
  - **Mobile Keyboard Accessory Bar:**
    - Toggleable text-input bar (`OutlinedTextField` / `OutlinedSecureTextField` switched automatically when `focused_input_type == "password"`, with `autoCorrectEnabled = false`) + quick keys (`Tab`, `Enter`, `Backspace`, `Esc`, `Paste`).
  - **Bottom Handoff Bar:**
    - Explicit 2-step confirmation (or clear primary confirmation dialog when returning an authenticated session) on **"Hand Back to Bot"** -> resolves `browser.handoff` with `outcome = "completed"`, closes WS, clears bitmaps, and returns to the live chat thread as the agent resumes.
    - **"Cancel Handoff"** -> resolves with `outcome = "cancelled"`.
- **`Host > Runtime > Browsers`:**
  - Add `RuntimeSubMode.BROWSERS("Browsers")` to `HostControlModels.kt` and `RuntimeAndMemoryPane.kt`.
  - Lists active named browser sessions across profiles with current URL/title, status, idle time, and **Peek** (read-only stream) / **Take Control** / **Close Session** actions.

#### 2.4 Phase 2 Verification Gate
- Protocol serialization + `GatewaySessionEngine` routing tests for `browser.handoff` (including `request.cancel` settlement & `open_requests` replay).
- `BrowserStreamClient` MockWebServer tests verifying ticket-in-subprotocol auth, cleartext policy enforcement, frame-ack backpressure, and input redaction.
- Coordinate-mapping math unit tests (zoom/pan + aspect-ratio letterboxing -> exact normalized `[0..1]` coordinates).
- Robolectric Compose tests verifying `FLAG_SECURE` set/restore lifecycle, `BrowserHandoffCard` rendering, `LiveBrowserSheet` hand-back flow, and `Host > Runtime > Browsers` list.

---

### Phase 3A: Unified Event-Driven Routines & Webhook/Mail Triggers (`Routines`) [DONE — `v1.3.0`]
**Objective:** Extend background automation beyond cron schedules so teammates wake automatically on verified webhooks, inbound emails, or GitHub events—safely isolated against prompt injection and runaway loops.

#### 3A.1 Thin Hermes Gateway Contract (`event_triggers_v1`)
- **REST Endpoints (`/api/triggers/*`, profile-scoped or `profile=all`):**
  - `GET /api/triggers?profile=<name|all>` -> list configured event triggers with `id`, `name`, `source` (`webhook` | `email` | `github` | `inbox`), `profile`, `enabled`, `filter_expr` (structured JSON predicate, e.g., `sender_glob`, `subject_contains`, `event_type`, `repo`, `branch`), `prompt`, `skills`, `deliver` (`teammate` | `inbox` | `local`), `cooldown_s`, `max_runs_per_day`, `runs_today`, `last_triggered_at`, `last_status`, `last_error`, `webhook_url` (read-only), `has_signing_secret`.
  - `POST /api/triggers` / `PUT /api/triggers/{id}` / `DELETE /api/triggers/{id}`
  - `POST /api/triggers/{id}/pause` / `POST /api/triggers/{id}/resume`
  - `POST /api/triggers/{id}/test` (dry-run sample payload -> shows whether filter matched + rendered prompt without side effects)
  - `GET /api/triggers/{id}/deliveries?limit=25` -> recent received events (`matched` | `filtered` | `rate_limited` | `signature_failed` | `dispatched` | `failed`) with deep link to `run_session_id`.
- **WS Event:** Push `triggers.changed` (mirroring `cron.changed`) for live UI refresh.
- **Mandatory Backend Safety Controls:**
  1. **Fail-Closed Auth on Ingress:** Webhook triggers require HMAC-SHA256 signature verification (`X-Hub-Signature-256` / `X-Hermes-Signature-256`); unsigned or mismatched requests are rejected (`401`) and logged as `signature_failed`.
  2. **Deduplication & Loop Guard:** Deduplicate by delivery/message ID (`24h` window), enforce per-trigger `cooldown_s` (default `60s`), `max_runs_per_day` (default `25`), and `max_concurrent_runs = 1` per trigger.
  3. **Prompt-Injection Framing:** Wrap external event payloads in explicit untrusted delimiters (`<untrusted_event_payload source="...">...</untrusted_event_payload>`) and run event-triggered turns under the profile's `background_routine` approval context (see Phase 4) so untrusted emails/webhooks cannot execute privileged tools unapproved.

#### 3A.2 Hylo UI & Protocol (`:core:protocol` + `:core:network` + `:app/ui/routines`)
- **Tab Ergonomics (Respecting UX Review `C1`):**  
  Do **not** cram a 5th tab into `RoutinesHubTab` (`CRON | BLUEPRINTS | INBOX | KANBAN`). Instead, upgrade the `CRON` tab label to **Schedules & Events** (or **Routines**) with a clean `FilterChip` bar inside the pane: **`All` | `Scheduled` | `Events`**.
- **Files:** `Wave4RoutinesModels.kt` (or new `TeammateTriggersModels.kt`), `HermesGatewayWave4RoutinesRestExtensions.kt`, `RoutinesModels.kt`, `RoutinesViewModel.kt`, `CronRoutinesPane.kt`, new `EventTriggersSheet.kt`.
- **UI Capabilities:**
  - Unified trigger cards showing source badge (`WEBHOOK` / `EMAIL` / `GITHUB` / `CRON`), target teammate `AgentPolygonAvatar`, filter summary, today's run budget (`3 / 25`), last status, and Pause/Resume/Test/Logs actions.
  - **Create / Edit Trigger Sheet** (using `rememberSaveable` / ViewModel draft state to avoid rotation loss per UX review `E1`): pick source type, target teammate, structured filter fields, skill/prompt, delivery target (defaulting to teammate thread), cooldown & daily budget cap, and one-tap copy of webhook URL (with `FLAG_SECURE` reveal/rotate for signing secret).
  - **Delivery History Sheet:** Inspect recent matched vs. filtered/rejected events and jump straight into any triggered run session.

#### 3A.3 Phase 3A Verification Gate
- Protocol + REST client unit tests for `/api/triggers/*` and `triggers.changed` WS event.
- Robolectric Compose tests for `All | Scheduled | Events` filtering, trigger creation form rotation survival, `FLAG_SECURE` signing-secret display, and delivery log deep links.

---

### Phase 4: Deterministic Standing Approval Rules ("Auto Review") & Cross-Bot Pings (`Agents` + `Chats`) [DONE — `v1.5.0`]
*(Sequenced ahead of Phase 3B because standing guardrails make Phases 1–3A genuinely usable day-to-day without notification fatigue.)*

**Objective:** Allow trusted background routines and teammates to run smoothly without constant phone interruptions, while enforcing deterministic, prompt-injection-proof guardrails—and enabling lightweight cross-teammate consultation.

#### 4.1 Deterministic `approval_rules.yaml` + Save-Time Plain-English Compiler (`approval_rules_v1`)
> **Critical Architectural Rule:** **Never use an LLM at runtime to approve tool calls.** Runtime approval evaluation MUST be 100% deterministic, zero-latency, auditable, and immune to prompt injection. Natural language is used **only at rule-authoring time** to compile a structured rule that Jason explicitly reviews and confirms.

- **4-Tier Deterministic Evaluation Precedence (per profile `<profile>/approval_rules.yaml`):**
  1. **Tier 0 — Hardcoded Floor (Non-Overridable):** `sudo`, `secret`, `vault.*`, `smart_denied == true`, `risk in {"high","critical","destructive","danger"}`, destructive shell patterns, and financial/outbound-payment tools ALWAYS emit `approval` (`ask_first`).
  2. **Tier 1 — Explicit `deny` Rules:** Immediately deny matching actions with reason.
  3. **Tier 2 — Explicit `ask_first` Rules:** Force interactive approval even if a broader allow rule exists (e.g., outbound email sends, `git push --force`, write access outside workspace).
  4. **Tier 3 — Explicit `always_allow` Rules:** Auto-approve matching low-risk actions; record an audit entry in the session tool timeline (`auto_approved_by_rule_id`).
- **Rule Schema:**
  ```yaml
  version: 1
  rules:
    - id: "rule_read_notes"
      effect: "always_allow"        # deny | ask_first | always_allow
      kind: "access"                # command | access | network | tool
      access: "read"                # read | read_write (for kind=access)
      path_glob: "~/notes/**"
      context: "any"                # any | interactive | background_routine
      label: "Read Markdown notes"
      enabled: true
      created_at: "2026-12-16T12:00:00Z"
      expires_at: null
  ```
- **Thin Hermes Gateway Endpoints (`/api/profiles/{name}/approval-rules`):**
  - `GET /api/profiles/{name}/approval-rules` -> `{ rules: [...], tier0_summary: [...] }`
  - `POST /api/profiles/{name}/approval-rules` / `PUT .../{rule_id}` / `DELETE .../{rule_id}`
  - `POST /api/profiles/{name}/approval-rules/compile` -> accepts `{ plain_english: "Allow reading ~/notes and GET requests to api.github.com" }`, returns `{ proposed_rules: [...], warnings: [...], rejected_tier0: [...] }` (does NOT save until user confirms via `POST`!).
  - `POST /api/profiles/{name}/approval-rules/simulate` -> test a sample `(kind, command/path/host, context)` against current rules to verify effective tier + matching rule ID.

#### 4.2 Upgrading `ApprovalCard` & `Agents > [Profile] > Guardrails` (`:app`)
- **Files:** `ServerRequestDeck.kt`, `ChatThreadViewModel.kt`, `AgentsStudioModels.kt`, `AgentsStudioViewModel.kt`, `AgentsStudioScreen.kt`, new `ApprovalRulesSheet.kt`.
- **Upgrade Existing `ApprovalCard` Armed `Always` Flow:**
  - Keep Hylo's existing 2-step arming guard (`400ms` double-tap debounce, `4s` auto-disarm).
  - When the user arms `Always`, show the **exact structured rule scope** that will be persisted (e.g., `"Tap again to always allow: NETWORK api.github.com for @research"`).
  - On confirm, send `ApprovalChoice.ALWAYS` (which Hermes persists into `approval_rules.yaml` with a real `rule_id` so it is later visible and revocable in `Guardrails`).
  - For Tier-0 / `isHighRiskApproval()` requests, `Always` remains disabled/hidden (`allowPermanent == false`).
- **Add `Guardrails` Section in `Agents > [Profile]`:**
  - Accessible directly from `ActiveAgentHeroCard` (alongside `SOUL.md`, `Identity`, `Bot Chat`).
  - Displays non-editable **Protected Floor (Tier 0)** summary + categorized `Deny` / `Ask First` / `Always Allow` segmented rule list with enable toggles, context badges (`Interactive` / `Routines`), expiry, and swipe/button delete.
  - **"Add rule in plain English"** composer -> calls `/compile` -> renders a clear structured diff/preview card -> requires explicit **"Save Rule"** tap.

#### 4.3 Lightweight Cross-Bot Consultation (`agent.ping` — `agent_ping_v1`)
- **Hermes Tool Contract (`agent.ping`):**
  - Input: `{ target_profile, question, context_summary?, read_only: true, timeout_s: 60 }`
  - **Mandatory Guardrails:**
    - `call_chain` tracking + cycle rejection (`target_profile in call_chain` -> error).
    - Hard `max_hop_depth = 2` (a pinged bot cannot fan out indefinitely).
    - `read_only = true` default (prevents silent cross-profile mutations unless explicitly opted in and approved).
    - Bounded wall-clock timeout & token cap; does NOT pollute the target teammate's canonical DM thread (runs as an ephemeral `source = "ping"` sub-turn linked by `ping_session_id`).
- **Hylo UI (`ChatThreadScreen.kt`):**
  - Detect `tool.start` / `tool.complete` where `name == "agent.ping"` and render a dedicated teammate-branded collapsible pill showing the target teammate's `AgentPolygonAvatar`, question snippet, live wavy progress bar while awaiting reply, duration, and expandable response text.

#### 4.4 Phase 4 Verification Gate
- Protocol + REST tests for `/approval-rules`, `/compile`, `/simulate`, and Tier-0 non-override behavior.
- Robolectric Compose tests for `ApprovalCard` rule-scope arming preview, `Guardrails` rule toggle/delete/plain-English compile-then-confirm flow, and `agent.ping` tool pill rendering.

---

### Phase 5: Pinned Living Boards & Multi-Profile Android 16 Presence (`:core:genui` + `:app/system`) [DONE — `v1.5.0`]
**Objective:** Surface routine outputs and teammate state as live, glanceable native UI and reliable Android 16 notifications rather than buried chat logs.

#### 5.1 Pinned Living Boards Inside Hylo (`:core:genui` + `:app`)
- **Files:** `GenUiLivingBoardRegistry.kt`, `AgentsStudioScreen.kt`, `ChatsHubScreen.kt`, `ChatThreadScreen.kt`, `AgentProfileDao.kt`.
- **Pinning Mechanism:**
  - Add a **"Pin to Teammate"** / **"Pin to Today"** action in `GenUiBoardHost`'s header overflow menu (alongside existing Expand & Version history).
  - Persist `pinnedBoardId` on `AgentProfileEntity` (Room v4 column added in Phase 1) and optionally sync via profile metadata (`PUT /api/profiles/{name}/pinned-board`) when gateway supports it.
  - Mount `GenUiBoardHost` inside `ActiveAgentHeroCard` (expandable **"Living Board"** section) and a collapsible **"Today"** board sheet accessible from `Chats Hub` using synthetic registry session keys (`"pinned::profile::<profileName>"` and `"pinned::today"`) so they never collide with in-transcript `DuplicatePointer` ownership in `GenUiLivingBoardRegistry`.
  - Auto-refresh pinned boards in place (`loadOrRefreshBoard(..., forceRefresh = true)`) when `GatewayEvent.CronChanged` or `GatewayEvent.SessionsChanged` fires for that profile.

#### 5.2 Multi-Profile Android 16 Live Updates & Background Delivery Reliability (`:app/system`)
- **Files:** `GatewayEvents.kt`, `HyloLiveUpdateManager.kt`, `HyloSystemIntents.kt`, `HyloWidgets.kt`, `res/layout/widget_hylo_*.xml`.
- **Fix Multi-Profile Attribution in `HyloLiveUpdateManager`:**
  - Propagate owning `profile` on `GatewayEventEnvelope` (resolved from `sessionProfiles` / `ReplayWatermark.profileName` / event payload `profile`) instead of falling back to `primaryMachine.activeProfileName`.
  - Tag `LiveTurnSnapshot` with `profileName` and `isRoutine: Boolean` so background routine runs and teammate turns display `@research · Morning Brief` (and tinted segment color) accurately.
  - Add `LiveTurnStage.BROWSER_HANDOFF` / high-priority `CHANNEL_APPROVALS` alert for `ServerRequestPayload.BrowserHandoff` (strictly tap-to-open with `EXTRA_INTERNAL_TOKEN`, opening directly into the session's `LiveBrowserSheet`).
- **Specific, Actionable Routine & Background Notifications (Replace Generic `"Scheduled routine update"`):**
  - *Problem today:* `HyloLiveUpdateManager.kt` (`GatewayEvent.CronChanged`, lines 523–554) posts a generic `"Scheduled routine update"` / `"Scheduled routine activity updated. Open Routines to inspect."` notification on a single `CRON_CHANGED_NOTIFICATION_ID` linking only to `TopLevelDestination.ROUTINES`, and `BackgroundComplete` (lines 508–520) uses a generic `"Background task complete"` title.
  - **Specific title & `BigTextStyle` body:** Include the owning teammate/profile, exact routine/trigger/task name, and outcome in the title (e.g., `"@radar · Morning Brief finished"` or `"@deal-hunter · Price Watch failed"`), and show the actual 1–2 line output summary or concise error reason in the body.
  - **Hydrate run details & suppress non-run noise:** On `CronChanged` (and `TriggersChanged`), consume enriched payload fields (`profile`, `job_id`, `job_name`, `run_session_id`, `status`, `preview`) when the gateway provides them, or resolve the latest finished/unread item via `inbox.list` / recent cron runs on stock gateways; suppress silent edit/pause/no-op ticks and deduplicate alerts by `(profile, job_id, run_id)`.
  - **Per-run notification IDs & direct deep links:** Replace the single `CRON_CHANGED_NOTIFICATION_ID` overwrite with per-run/per-routine notification IDs grouped under a Hylo summary notification, and sign tap intents (`EXTRA_INTERNAL_TOKEN`) to deep-link directly to the resumable run session, the owning teammate's canonical thread (with its Routine Delivery), or the specific Routine Inbox entry instead of the generic Routines tab.
- **Background Delivery Reality Check (Important Mobile Constraint):**
  - Because Hylo connects over `/api/ws` without centralized cloud push (FCM), Android Doze can freeze the socket when Hylo is long-backgrounded. Address this explicitly in two tiers:
    1. **Zero-infra tier (Phase 5A):** Pair Hylo's existing battery-optimization exemption flow (`v1.2.1`) with an optional **WorkManager periodic sync** (15-min floor) that refreshes `inbox.list` + cached pinned Living Boards for widgets, plus an opt-in **"Keep teammate alerts live"** low-priority foreground service notification toggle in **Host > Config > App Settings > Android 16 System** for power users who want instant background `browser.handoff` / `approval` delivery.
    2. **Optional Self-Hosted Push Bridge (Future / 5B):** Support UnifiedPush / `ntfy` wake pings from Hermes Gateway that nudge Hylo to reconnect `/api/ws` and fetch open requests without routing message payloads through third-party servers.
- **Home Screen Widgets (`HyloWidgets.kt`):**
  - Remember `HyloWidgets` uses XML `RemoteViews` (and UX review `A4` flagged sub-48dp widget rows!).
  - Upgrade / add two `48dp`-compliant M3E widgets:
    1. **Teammates Quick-DM Widget:** Displays up to 4 pinned teammates with status indicators (`●` running / unread count), tapping deep-links straight into each teammate's canonical thread (`ACTION_OPEN_SESSION` signed with `EXTRA_INTERNAL_TOKEN`).
    2. **Living Brief Widget:** Renders cached top KPIs (up to 3 metric pills) + top 3 checklist/summary lines from a pinned `hermes-genui` board (using Room/DataStore cached JSON — no Compose Canvas inside `RemoteViews`), with a tap-through to open the full interactive Living Board inside Hylo.

#### 5.3 Phase 5 Verification Gate
- Unit tests for `HyloLiveUpdateManager` multi-profile attribution, specific routine/background notification formatting (profile + routine name + preview text, non-run `cron.changed` suppression/dedup, per-run notification IDs, and direct signed deep-link intents), `BrowserHandoff` notification security (zero one-tap actions, signed intent), and `GenUiLivingBoardRegistry` synthetic pinned scope isolation.
- Widget snapshot & `RemoteViews` unit tests verifying `>= 48dp` targets, `EXTRA_INTERNAL_TOKEN` signing, and graceful empty/offline rendering.

---

### Phase 3B (Deferred / Experimental): Show-Once Browser Workflow Capture ("Teach Routine") [REMAINING]
*(Deliberately sequenced last: depends on Phase 2's Live Browser stream, Phase 3A's triggers, and Phase 4's guardrails, and carries the highest DOM-brittleness and PII-leak risk.)*

**Objective:** Let Jason demonstrate a browser workflow once inside `LiveBrowserSheet` and review a synthesized `SKILL.md` + routine draft before saving.

- **Thin Hermes Gateway Extension (`browser_record_v1`):**
  - Toggle recording via `{ type: "record", enabled: true }` on `/api/browser/stream/{session}`.
  - **Semantic Target Capture (No Brittle Raw Pixels):** On every user tap/input, the gateway queries CDP `DOM.getNodeForLocation` + `Accessibility.getPartialAXTree` to record `{ action, url_pattern, role, accessible_name, visible_text, css_selector, test_id }` rather than raw `(x, y)` pixels.
  - **Mandatory Secret & PII Scrubbing (Fail-Closed):**
    - Any input targeting `<input type="password">`, `autocomplete` in `{current-password, new-password, one-time-code, cc-number, cc-csc}`, or matching secret heuristics is **immediately redacted before storage or LLM synthesis** and emitted as `{{vault:<origin>}}` or `{{ask_user:<field_label>}}`.
    - Recorded steps are never written to unencrypted logs.
  - `POST /api/browser/recordings/{id}/synthesize` -> compiles semantic step trace into a **draft** `SKILL.md` + suggested routine prompt/schedule for explicit user inspection (never auto-installed!).
- **Hylo UI:**
  - **"Teach Routine"** entry point in `Routines` and a **Record** toggle pill inside `LiveBrowserSheet` (with unmistakable red recording indicator + step counter + "Pause / Stop & Draft Skill").
  - Opens a **Review Draft Skill** sheet displaying the step list, redacted placeholder callouts (`{{vault:...}}`), editable `SKILL.md` Markdown, and explicit **"Save Skill"** / **"Save & Schedule Routine"** buttons (reusing `/api/skills/create` + `/api/cron/jobs` or `/api/triggers`).

---

## 6. Security Threat Model & Mitigations

| Threat | Attack Vector | Mitigation Enforced by Plan |
| :--- | :--- | :--- |
| **Credential leakage during Live Browser takeover** | Screenshots, recents thumbnails, clipboard/IME logs, or Coil disk cache capturing passwords/2FA codes | Mandatory `FLAG_SECURE` window lifecycle; in-memory-only frame decode (zero disk cache); `KeyboardType.Password` when `focused_input_type == "password"`; redacted input logging |
| **Recorded secrets leaking into `SKILL.md` (Phase 3B)** | User demonstrates a login flow during Teach Routine | Server-side DOM input-type + `autocomplete` + entropy scrubbing to `{{vault:<origin>}}` / `{{ask_user}}` prior to synthesis; mandatory human review before save |
| **Indirect prompt injection via Event Triggers (Phase 3A)** | Malicious inbound email or forged webhook instructs teammate to run shell commands or exfiltrate data | Fail-closed HMAC verification on webhooks; `<untrusted_event_payload>` framing; `background_routine` approval context; Tier-0 non-overridable floor; per-trigger cooldown & daily run budget |
| **Auto-approval privilege escalation (Phase 4)** | Ambiguous plain-English rule or prompt-injected LLM judge approving destructive actions | Zero LLM runtime judge; deterministic 4-tier YAML evaluator; hardcoded Tier-0 floor (`sudo`, `secret`, `vault.*`, `smart_denied`, destructive); explicit structured preview before saving compiled rules |
| **Cross-bot ping loops / credential confusion (Phase 4)** | Bot A pings Bot B which pings Bot A, or Bot A uses Bot B to execute unapproved mutations | `call_chain` cycle detection, `max_hop_depth = 2`, wall-clock/token caps, `read_only = true` default |
| **Notification / Widget Intent spoofing (Phases 2 & 5)** | Malicious third-party Android app firing `ACTION_OPEN_SESSION` / `browser.handoff` | Every internal deep link validated with constant-time `MessageDigest.isEqual` against `EXTRA_INTERNAL_TOKEN`; high-risk & `browser.handoff` alerts strictly tap-to-open |

---

## 7. Delivery Sequence, Risk Profile & Status

| Phase | Scope | Hermes Gateway Work | Hylo Work | Risk | Order | Status |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **Phase 1** | Persistent Teammate Threads + Routine Deliveries | **None** (optional `deliver: "teammate"`) | Room v4, `GatewaySessionEngine`, `ChatsHub` strip, `ChatThread` deliveries | Low | **1st** | **Done (`v1.3.0`)** |
| **Phase 2** | `browser.handoff` + `FLAG_SECURE` `LiveBrowserSheet` + `Host > Runtime > Browsers` | Thin (`browser.handoff` + CDP `startScreencast` WS + `/api/browser/sessions`) | `BrowserStreamClient`, `LiveBrowserSheet`, `ServerRequestDeck`, `RuntimeAndMemoryPane` | Medium-High | **2nd** | **Done (`v1.3.0`)** |
| **Phase 3A** | Unified Event Triggers (Webhook/Mail/GitHub) | Medium (HMAC router, dedup, framing, `/api/triggers/*`) | `Routines` `All \| Schedule \| Events` filter, trigger editor, delivery logs | Medium | **3rd** | **Done (`v1.3.0`)** |
| **App Mode & Chat UX** | Bot/Classic modes + Chat Settings & per-chat display + Host polish | **None** | Room v5, `BotModeChatsContent`, `ChatSettingsSubScreen`, `ChatDisplaySettingsSheet`, Host/Shell polish | Low-Medium | **Companion** | **Done (`v1.4.0`)** |
| **Phase 4** | Deterministic `approval_rules.yaml` + Guardrails UI + `agent.ping` | Medium (4-tier evaluator, `/compile`, `agent.ping` tool) | `ApprovalCard` rule preview, `Agents > Guardrails`, ping tool pill | Medium | **4th** | **Done (`v1.5.0`)** |
| **Phase 5** | Pinned Living Boards + Multi-Profile Android 16 Presence + Widgets | Minimal (optional pinned-board sync + profile tag on events) | `HyloLiveUpdateManager` attribution & `BROWSER_HANDOFF`, `GenUiBoardHost` pinning, `RemoteViews` 48dp widgets, WorkManager sync + keep-alive service | Low-Medium | **5th** | **Done (`v1.6.0`)** |
| **Phase 3B** | Show-Once Browser Recorder ("Teach Routine") | High (CDP DOM/AX observer, PII scrubber, `SKILL.md` synthesizer) | Record controls in `LiveBrowserSheet`, Draft Skill review sheet | High | **6th** | **Remaining (Deferred)** |
| **Chat Voice Settings** | Collapsed Voice Button & Dictation modes | `/api/audio/*` Live Voice + server STT | Composer mic (`RECORD_AUDIO`), local STT, Wave 6 audio integration | Medium | **Wave 6** | **Remaining (Deferred)** |
| **Phase 5B Push Bridge** | Self-hosted UnifiedPush / `ntfy` wake bridge | Push wake relay | UnifiedPush receiver waking background sync without FGS | Low-Medium | **Optional** | **Remaining (Optional)** |
| **Nous Portal Sign-In** | Direct Nous Portal OAuth for Hermes Cloud agents & subscription models | Nous Portal OAuth + `/api/cloud/*` agent discovery & subscription model routing | Onboarding & Manage Hosts **Sign in with Nous Portal** (device code + Keystore), cloud agent auto-discovery, Nous subscription model & quota UI | Medium | **Parallel** | **Done (`v1.5.0`)** |

### Delivery Checkpoint (`v1.6.0` + post-release widget polish)
Phases **1**, **2**, and **3A** landed in **`v1.3.0`**, followed in **`v1.4.0`** by **Bot Mode / Classic Mode**, **Chat Settings & Per-Chat Display Controls**, active-agent indicators, and Host control-plane polish. In **`v1.5.0`** Hylo shipped **Phase 4** (`approval_rules_v1`, `ApprovalRulesSheet`, `agent.ping`), **Nous Portal Login & Hermes Cloud Agents**, **Specific Routine vs. Live-Chat Notification Controls**, **Bot Mode Header & Guide**, and security hardening. In **`v1.6.0`** (`19f5e13`) Hylo shipped **Phase 5** (5A pinned-board scopes/prefs/signed intents, 5B Pinned Living Boards UI + deep-link routing, 5C `BROWSER_HANDOFF` Live Updates + Tier 5A WorkManager sync/opt-in keep-alive + 48dp M3E Teammates/Living Brief Home Widgets, plus `P5-FIX` `dcac37e` verified by `P5-REVIEW-R2` APPROVED and `P5-CRITIQUE-R2` HOLDS `0/0/0`, 367/367 tests across 7 modules). Post-release widget corner & Teammates 4x2 grid fixes (`c2bd196`, `cb4c39b`) sit on local `main` ready for `v1.6.1`. Remaining work is optional `v1.6.1` polish (`unpinFromToday()` immediate brief cache clear), deferred **Phase 3B** (show-once browser workflow capture), **Wave 6 Voice/Dictation**, optional **Phase 5B** UnifiedPush/`ntfy` wake bridge, and optional Hermes Gateway companion extensions.
