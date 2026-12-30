# Hylo Offline Demo Mode: Technical Specification & Architecture (`PLAN-offline-demo-mode.md`)

*Authority:* Binding technical specification for **Hylo Offline Demo Mode** (`app.pixelmark.hylo`, baseline `main` @ `50ca1fa`, `v1.20.2` / `versionCode 41` -> target `v1.21.0` / `versionCode 42`).  
*Companion Creative Contract:* `docs/creative/DIRECTION-offline-demo-mode.md` (governs UI copy, button labels, visual placement, and seeded prose; this plan governs architecture, fail-closed network isolation, persistence/cleanup invariants, owned files, and verification tests).  
*Git Branch:* `feat/offline-demo-mode` (branched from `main` @ `50ca1fa`). Downstream `designer`, `coder`, and `reviewer` cards MUST commit on `feat/offline-demo-mode` and must not merge to `main` before reviewer approval.  
*Flavors:* Both `play` and `foss` (`minSdk = 29`, `targetSdk = 36`, `compileSdk = 37`). Zero new Android permissions and zero Room schema migrations (database remains version `8`).

---

## Context & Problem Statement

Google Play Console's **App access / Sign-in details** review step requires Play reviewers to explore every major surface of Hylo without creating an account, paying, starting a free trial, or depending on an external server staying online during the review window.

On `50ca1fa`, a fresh install lands on `OnboardingScreen` ("Link your gateway") inside `MainActivity.kt` (`!deckState.hasPairedMachine`). There is no way past onboarding without pairing a live Hermes Gateway Webapp or signing into Nous Portal. Offline Demo Mode provides a deterministic, fail-closed, 100% local sandbox that exercises Hylo's real ViewModels, Room DAOs, GenUI engine, Markdown/LaTeX renderer, Unified Inbox, Routines/Kanban, and Host Control Plane in airplane mode with zero network I/O.

---

## Numbered Architectural Decisions (`D1`..`D6`)

### D1. Architecture & Intercept Layer (Dual-Seam In-Process Demo Transport)

#### Decision
Implement Offline Demo Mode at the **transport boundary** rather than scattering `if (isDemo)` branches across 30+ ViewModels and screens:

1. **Sentinel Demo Identity** (`core/network/.../demo/DemoModeConstants.kt`):
   - `DEMO_MACHINE_ID = "__hylo_demo__"`
   - `DEMO_HOST = "demo.hylo.invalid"` (RFC 2606 / RFC 6761 reserved `.invalid` TLD)
   - `DEMO_BASE_URL = "https://demo.hylo.invalid"`
   - `DEMO_INBOX_HOST = "inbox.demo.hylo.invalid"`
   - `DEMO_INBOX_BASE_URL = "https://inbox.demo.hylo.invalid"`
   - `DEMO_SENTINEL_TOKEN = "demo-offline-local"` (in-memory only; **never** persisted to Android Keystore / `CredentialVault`).
2. **Synchronous + Reactive Demo State Holder** (`core/network/.../demo/DemoModeState.kt`):
   - Singleton backed by an `AtomicBoolean` + `MutableStateFlow<Boolean>` mirrored with a dedicated synchronous `SharedPreferences` flag (`"hylo_demo_mode"`, key `"active"`) AND `HyloPreferencesRepository`'s DataStore key `demo_mode_active` (`UserPreferences.isDemoModeActive`).
   - Why both: reading `SharedPreferences` synchronously in `DemoModeState` initialization guarantees the OkHttp interceptor and DNS blocker are fail-closed from the very first instruction of cold process start (`HyloApplication.onCreate()`), closing any async DataStore hydration race.
3. **HTTP REST Seam: `DemoModeOkHttpInterceptor` (Index 0 on Hilt's Shared `OkHttpClient`)**:
   - Installed **first** in `NetworkModule.provideOkHttpClient(...)`, ahead of `CleartextEnforcingInterceptor` and ahead of DNS/socket connect.
   - Intercepts all `OkHttpClient.newCall(request)` traffic:
     - `request.url.host == "demo.hylo.invalid"` -> handled synchronously in-process by `DemoGatewayHttpRouter`, returning synthetic HTTP `200 OK` JSON (`application/json; charset=utf-8`) built with `HyloJson` and real `:core:protocol` DTO serializers. Never calls `chain.proceed(request)`.
     - `request.url.host == "inbox.demo.hylo.invalid"` -> handled synchronously in-process by `DemoInboxHttpRouter`, returning synthetic HTTP `200 OK` JSON built with `HermesInboxJson`. Never calls `chain.proceed(request)`.
     - **Any other host while `demoModeState.isActive == true`** -> throws `DemoOfflineBlockedException : IOException` immediately pre-DNS. Never calls `chain.proceed(request)`.
4. **WebSocket Seam: `DemoAwareWebSocketFactory` (`okhttp3.WebSocket.Factory`)**:
   - **Empirical OkHttp constraint:** An OkHttp application `Interceptor` cannot fabricate a `WebSocket` upgrade. In OkHttp 4.x/5.x, `RealWebSocket.connect()` requires a real underlying TCP `Exchange` (`response.exchange`) to create WebSocket streams after HTTP `101`; returning a synthetic `101` `Response` from an interceptor fails with a protocol/exchange error.
   - Therefore `GatewaySessionEngine` accepts a `webSocketFactory: WebSocket.Factory` parameter (defaulting to `wsHttpClient` to keep all existing unit test constructors source-compatible). `NetworkModule.provideGatewaySessionEngine` supplies `DemoAwareWebSocketFactory(realFactory = wsHttpClient, demoState = demoModeState, demoGatewayBackend = demoGatewayBackend, scope = scope)`.
   - When `request.url.host == "demo.hylo.invalid"`, `DemoAwareWebSocketFactory` returns an in-process `DemoGatewayWebSocket : okhttp3.WebSocket` that speaks the real `hermes-gateway-v1` JSON-RPC 2.0 protocol directly to `GatewaySessionEngine`'s real `WebSocketListener` (`onOpen`, `gateway.ready`, `client.hello`, `runtime.describe`, `profiles.list`, `session.*`, `prompt.submit`, streaming `message.delta`, `groups.*`, `subagent.*`, `process.*`, `inbox.*`, `model.options`, `usage.bars`, etc.).
   - When `demoModeState.isActive == true` and `request.url.host != "demo.hylo.invalid"`, `DemoAwareWebSocketFactory` fails closed without dialing a socket, invoking `listener.onFailure(noopSocket, DemoOfflineBlockedException(...), null)`.
5. **Why This Beats Scattering `if (isDemo)` Across ViewModels**:
   - `GatewaySessionEngine` runs its real authority handshake and publishes real `ConnectionStatus.Connected`, real `_serverCapabilities`, real `GatewayEventEnvelope`s, and real `AgentProfileDao` sync.
   - `HermesGatewayRestClient` + Wave 3/4/6 extensions, `GenUiBoardRepository`, `AuthenticatedGatewayMediaLoader`, `ChatsHubViewModel`, `ChatThreadViewModel`, `AgentsStudioViewModel`, `RoutinesViewModel`, and `HostControlViewModel` all execute their normal production code paths against deterministic in-memory state.
   - Only lifecycle orchestration (`OnboardingViewModel`, `StudioDeckViewModel`, `MainActivity`, `HyloBackgroundSyncWorker`, `HermesInboxRepository`, `ChatLinkPreviewRepository`, `BrowserStreamClient`, `HyloTeammateKeepAliveService`) needs explicit demo awareness.

#### Complete Audit of Network Bypass Points (Verified on Disk)

| # | Surface / File (Verified Path) | How It Could Touch Network | Demo Mode Mitigation |
| :--- | :--- | :--- | :--- |
| 1 | `NetworkModule.provideOkHttpClient` (`core/network/.../di/NetworkModule.kt`) | Shared HTTP pool used by `HermesGatewayRestClient`, Wave 3/4/6 extensions, `GenUiBoardRepository`, `AuthenticatedGatewayMediaLoader`, `NousPortalClient`, `TokenRefreshCoordinator` | Install `DemoModeOkHttpInterceptor` at index 0 + wrap `CleartextEnforcingDns` in `DemoBlockingDns(demoModeState, delegate)`. |
| 2 | `GatewaySessionEngine` (`core/network/.../GatewaySessionEngine.kt`) | `restClient.mintWsTicket()` + `wsHttpClient.newWebSocket(upgradeRequest, listener)` | Ticket served by `DemoModeOkHttpInterceptor`; WebSocket routed via `DemoAwareWebSocketFactory` to in-process `DemoGatewayWebSocket`. |
| 3 | `BrowserStreamClient` (`core/network/.../BrowserStreamClient.kt`) | `restClient.mintWsTicket()` + `wsHttpClient.newWebSocket(...)` | Short-circuit at start of `connect()` when `DemoModeConstants.isDemoMachineId(machine.machineId)` or `demoModeState.isActive`: emit clean simulated status message with zero HTTP/WS calls. Also wire `DemoAwareWebSocketFactory` as defense-in-depth. |
| 4 | **`HermesInboxRepository` (CRITICAL BYPASS FOUND)** (`app/.../ui/inbox/HermesInboxRepository.kt` L97-98, L1541) | Currently creates its own private `defaultInboxOkHttpClient()` bypassing Hilt's shared `OkHttpClient`, AND `buildHardenedInboxOkHttpClient` (`InboxTailscaleSecurityPolicy.kt` L312) defaults to `Dns.SYSTEM`. | Inject Hilt's shared `OkHttpClient` + `DemoModeState` into `HermesInboxRepository` (keep `internal constructor` intact for existing tests). Default `HermesInboxApiClient` and `HermesInboxSseClient` `dns` to `baseOkHttpClient.dns`. Supply in-memory `DEMO_SENTINEL_TOKEN` in `buildServerConfig` for `__hylo_demo__` (zero Keystore writes). |
| 5 | `HermesInboxSseClient` (`core/network/.../inbox/HermesInboxSseClient.kt`) | Opens long-lived HTTP stream `GET /api/events` | Short-circuit in `observeEvents()` BEFORE building a call: if host is `inbox.demo.hylo.invalid`, emit `HermesInboxSseEvent.Connected(rulesVersion = 1, cursor = 1L, rev = currentDemoRev)` and `awaitCancellation()`. If `demoModeState.isActive` and host is non-demo, emit `HermesInboxSseEvent.Error(SecurityBlocked)` + `Disconnected` immediately. |
| 6 | `HardenedCoilImageLoader` (`app/.../coil/HardenedCoilImageLoader.kt`) | `publicOnlyClient` uses `sharedOkHttpClient.newBuilder().dns(PublicOnlyDns())` | Inherits `DemoModeOkHttpInterceptor` at index 0 (blocks all remote images pre-DNS). Also pass `baseDns = sharedOkHttpClient.dns` into `PublicOnlyDns` for double fail-closed defense. |
| 7 | `ChatLinkPreviewRepository` (`app/.../ui/chat/ChatLinkPreviews.kt`) | `previewClient` fetches remote HTML + OpenGraph images via `PublicOnlyDns` | Inherits `DemoModeOkHttpInterceptor` at index 0; ALSO inject `DemoModeState` into `ChatLinkPreviewRepository` and return `null` early in `fetchPreview()` while `demoModeState.isActive`, and pass `baseDns = okHttpClient.dns` into `PublicOnlyDns`. |
| 8 | `NousPortalClient` (`core/network/.../NousPortalClient.kt`) | Device code OAuth, token refresh, cloud agent discovery (`portal.nousresearch.com`) | Built from Hilt's shared `OkHttpClient` -> blocked pre-DNS by `DemoModeOkHttpInterceptor` + `DemoBlockingDns` while demo mode is active. |
| 9 | `TokenRefreshCoordinator` (`core/network/.../TokenRefreshCoordinator.kt`) | `POST /auth/native/refresh` + `cloudPassMinter` | Built from shared `OkHttpClient`; ALSO short-circuit `refresh()` immediately for `DEMO_MACHINE_ID` (and demo HTTP router never returns 401). |
| 10 | `EndpointSecurityValidator` (`core/security/.../EndpointSecurityValidator.kt`) | `validate()` calls `dnsResolver.lookup()` only when `isCleartext == true`; `resolveForConnect()` always calls `dnsResolver.lookup()`. | For `https://demo.hylo.invalid`, `validate()` performs zero DNS lookups. Add an injectable `isNetworkBlocked: () -> Boolean = { false }` guard (wired from `DemoModeState::isActive` in DI) so `validate(isCleartext = true)` and `resolveForConnect()` also fail closed before `InetAddress.getAllByName` while demo mode is active. |
| 11 | `HyloBackgroundSyncWorker` & `InboxSyncTrigger` (`app/.../system/sync/HyloBackgroundSyncWorker.kt`, `app/.../system/notifications/InboxPushTransport.kt`) | Periodic 15m WorkManager sync + one-shot inbox mutation flush / delta sync | Return `Result.success()` immediately at top of `HyloBackgroundSyncWorker.performSync` when `DemoModeConstants.isDemoMachineId(machine.machineId)` or `prefs.isDemoModeActive`. Return no-op in `InboxSyncTrigger.enqueueMutationFlush` / `enqueueDeltaSync` for `DEMO_MACHINE_ID`. |
| 12 | `HyloTeammateKeepAliveService` (`foss` flavor) (`app/src/foss/.../HyloTeammateKeepAliveService.kt`) | Persistent WebSocket FGS in `foss` builds | In `ensureConnectionAndObserve`, if primary machine is `DEMO_MACHINE_ID`, call `stopSelf()` and do not reconnect. In `StudioDeckViewModel.applySystemReliabilityAction`, if demo mode is active, do not start FGS and show a calm simulated-in-demo notice. |
| 13 | `HyloLiveUpdateManager` (`app/.../system/notifications/HyloLiveUpdateManager.kt`) | Observes `GatewaySessionEngine` events and calls `restClient` / `INBOX_LIST` for routine hydration and posts OS notifications | Skip posting OS notifications and skip periodic routine baseline hydration when `machineId == DEMO_MACHINE_ID` so demo usage never spams the Android notification shade or triggers extra background work. |
| 14 | `SandboxedHtmlWebView` (`app/.../ui/common/HardenedWebViewFactory.kt`) | Renders HTML bodies in Inbox reader | Already fail-closed: `shouldInterceptRequest` returns HTTP 403 empty response for every subresource request. Zero JS, zero cookies. |
| 15 | External URL intents (`openSafeHyloUrl`, Privacy Policy) | User-tapped links open browser / Custom Tab | Never auto-invoked; demo seeded content avoids arbitrary third-party preview URLs. Privacy Policy link remains user-tapped only. |

---

### D2. Fail-Closed Network Guarantee

While `DemoModeState.isActive == true`, Hylo enforces a **three-layer fail-closed network barrier** so zero DNS lookups, TCP connections, TLS handshakes, HTTP calls, WebSocket upgrades, SSE streams, or token refreshes can leave the device, even if a caller invokes "Check host", triggers a sync, opens a chat with a URL, or taps arbitrary buttons:

1. **Layer 1 (Pre-DNS Application Interceptor):** `DemoModeOkHttpInterceptor` sits at index 0 of the shared `OkHttpClient` (and is automatically inherited by every `.newBuilder()` derivative: `HermesGatewayRestClient`, `NousPortalClient`, `TokenRefreshCoordinator`, `HermesInboxApiClient`, `HermesInboxSseClient`, `HardenedCoilImageLoader`, and `ChatLinkPreviewRepository`). Only `demo.hylo.invalid` and `inbox.demo.hylo.invalid` receive synthetic in-memory responses; every other host throws `DemoOfflineBlockedException` before `chain.proceed(request)`.
2. **Layer 2 (DNS Kill-Switch):** `DemoBlockingDns` wraps the root `CleartextEnforcingDns` and is forwarded into `InboxTailscaleDns` and `PublicOnlyDns`, plus `EndpointSecurityValidator`'s `isNetworkBlocked` guard. Even if an HTTP call somehow bypassed Layer 1, `lookup(hostname)` throws `UnknownHostException("DNS blocked in offline demo mode")` before touching `InetAddress.getAllByName`.
3. **Layer 3 (Streaming & Background Guards):**
   - `DemoAwareWebSocketFactory` intercepts all `WebSocket` creation for `GatewaySessionEngine` and `BrowserStreamClient`.
   - `HermesInboxSseClient` short-circuits SSE before `newCall`.
   - `TokenRefreshCoordinator` rejects refresh for `DEMO_MACHINE_ID`.
   - `HyloBackgroundSyncWorker` and `InboxSyncTrigger` short-circuit immediately for `DEMO_MACHINE_ID` / `isDemoModeActive`.
4. **No Accidental Mixed-Mode Probing:** Attempting to connect a real gateway ("Add machine" / "Connect gateway") while in demo mode ALWAYS exits demo mode cleanly first (see `D4`), transitioning `DemoModeState.isActive` to `false` only after all demo rows and streams are wiped. Thus real network probes and demo mode are mutually exclusive states.

---

### D3. Seeded Data & Interactive Behavior

#### Zero Schema Migration & Zero Keystore Secrets
- `HyloDatabase` stays at **version 8** (`core/database/schemas/` unchanged; zero new `Migration` objects).
- Demo mode is identified solely by `machineId == "__hylo_demo__"` + `UserPreferences.isDemoModeActive` (mirrored in `DemoModeState`).
- **Zero writes to Android Keystore (`CredentialVault`):** `HermesGatewayRestClient` and `GatewaySessionEngine` already tolerate `credentialVault.getCredentials(machineId) == null` when the server/interceptor accepts requests without a real token, and `HermesInboxRepository.buildServerConfig` supplies the non-persisted in-memory `DEMO_SENTINEL_TOKEN` for `__hylo_demo__`.

#### Seeded Room + In-Memory Dataset (Exact Structure)

> **Authority Note:** Exact display names, prose copy, `SOUL.md` blurbs, chat paragraphs, and canned replies are governed by `docs/creative/DIRECTION-offline-demo-mode.md`. This section locks the technical schema, IDs, counts, protocol shapes, and interactive state transitions.

1. **Demo Machine (`machines` table):**
   - `machineId = "__hylo_demo__"`
   - `displayName` = per `DIRECTION` (default fallback: `"Hylo Demo Studio"`)
   - `baseUrl = "https://demo.hylo.invalid"`
   - `authKind = AuthKind.SESSION_TOKEN`
   - `authProviderName = "demo-offline"`
   - `allowPrivateCleartext = false`
   - `activeProfileName = "default"`
   - `isPrimary = true`
   - `lastConnectedAtEpochMs = nowMs`
   - `createdAtEpochMs = nowMs`

2. **Teammate / Agent Profiles (4 profiles in `agent_profiles` + `profiles.list` + `/api/profiles/{name}/soul`):**
   - All colors use verified `AgentIdentityDefaults` constants and verified `AgentShapeId` strings:
     1. `profileName = "default"`, `seedColorArgb = AgentIdentityDefaults.IRIS_RELAY_ARGB` (`0xFF6246EA`), `shapeId = "COOKIE_9"`, `isDefault = true`, `isActiveOnHost = true`, `isPinned = true`, `canonicalSessionId = "demo-sess-brief"`, `pinnedBoardId = "d0000001"`
     2. `profileName = "research"`, `seedColorArgb = AgentIdentityDefaults.PETROL_TEAL_ARGB` (`0xFF007A87`), `shapeId = "CLOVER_4"`, `isActiveOnHost = true`, `canonicalSessionId = "demo-sess-arch"`
     3. `profileName = "ops"`, `seedColorArgb = AgentIdentityDefaults.COPPER_SPARK_ARGB` (`0xFFD15B24`), `shapeId = "PENTAGON"`, `isActiveOnHost = true`, `canonicalSessionId = "demo-sess-ops"`
     4. `profileName = "design"`, `seedColorArgb = AgentIdentityDefaults.PLUM_EDITORIAL_ARGB` (`0xFF9E2A6B`), `shapeId = "SUNNY"`, `isActiveOnHost = false`, `canonicalSessionId = "demo-sess-design"`
   - Each profile has realistic `modelName`, `providerName`, `description`, `botTitle`, and multi-section `SOUL.md` served via `GET /api/profiles/{name}/soul` (editable in memory via `PUT /api/profiles/{name}/soul`).

3. **Chats Hub Sessions (5 sessions in `session_summaries` + `session_transcript_cache` + `session.list`/`session.resume`/`session.transcript`):**
   - `demo-sess-brief` (`profileName = "default"`, `isPinned = true`, `source = "gui"`): **Flagship Showcase Session**. Transcript includes:
     - User prompt + assistant reply containing rich editorial Markdown: H1/H2/H3 headings, a GFM comparison table, a syntax-highlighted Kotlin code block, inline + display LaTeX math (e.g., `$\mathcal{O}(n \log n)$` and display equation `$$...$$`).
     - A collapsible thinking/reasoning trace (`StoredTranscriptRow.reasoning` populated).
     - Grouped tool call pills (`rowKind = "tool_call"` / `tool_result` with clean labels and args).
     - An inline standalone directive line:
       ```text
       ::blocks{id="d0000001"}
       ```
       **Critical Protocol Constraint (verified in `GenUiDirectiveParser.kt` L38):** `VALID_BLOCK_ID_REGEX` is `^[0-9a-f]{8}$`. Every demo GenUI block ID MUST be an 8-character lowercase hex string (`d0000001`).
     - `GET /api/plugins/hermes-genui/blocks/d0000001` returns a `GenUiBoardResponse` (`version = 1`) containing:
       - KPI metric cards (`metrics` / `stat` blocks)
       - A chart block (`chart`, `kind = "line"` or `"bar"`) with clean multi-point series
       - An interactive checklist block (`checklist`) whose items toggle locally and persist to in-memory `DemoGatewayState` via `PUT /api/plugins/hermes-genui/blocks/d0000001/state` (returning `GenUiAckResponse(ok = true)`).
       - `GET /api/plugins/hermes-genui/blocks/d0000001/state`, `/versions`, and `/markdown` all return valid protocol responses.
   - `demo-sess-arch` (`profileName = "research"`, `isPinned = false`, `source = "gui"`): Technical architecture comparison thread with table & citations.
   - `demo-sess-cron` (`profileName = "ops"`, `isPinned = false`, `source = "cron"`): Completed scheduled routine transcript so Cron badge/filtering is visible.
   - `demo-sess-ops` (`profileName = "ops"`, `isPinned = false`, `source = "gui"`): Direct teammate chat for Bot-First mode (`ops` canonical session).
   - `demo-sess-archive` (`profileName = "default"`, `isArchived = true`, `source = "gui"`): Archived session so the Archived filter is populated.
   - Optional 1 local `ChatFolderEntity` (`folderId = "demo-folder-1"`) + 1 `ChatTagEntity` (`tagId = "demo-tag-1"`) linked via `SessionTagCrossRefEntity` (all FK-cascaded on `machineId = "__hylo_demo__"`).

4. **Simulated Interactive Chat Streaming (`DemoGatewayWebSocket`):**
   - `prompt.submit` on any demo session (including newly created chats via `session.create`) immediately returns `PromptSubmitResult(admitted = true, submissionId = ..., sessionId = ..., executionGeneration = nextGen)` and launches a cancellable coroutine on `DemoGatewayWebSocket`:
     1. Emits `message.start` (user row + assistant turn start).
     2. Emits `thinking.delta` (1-2 short chunks of simulated reasoning).
     3. Emits `tool.start` followed by `tool.complete` (1 fast read-only simulated tool pill, e.g. `demo_workspace_lookup`, ~120ms).
     4. Selects a deterministic keyword-aware canned reply (copy from `DIRECTION`, clearly noting offline demo simulation and zero external requests) and streams it token/word-chunk by chunk via `message.delta` (default `30ms` per chunk; injectable `streamChunkDelayMs: Long = 30L` so Robolectric/unit tests run with `0L` delay without flakiness).
     5. Emits `message.complete`, `session.usage`, and `sessions.changed`.
     6. Appends both user and assistant `StoredTranscriptRow`s to `DemoGatewayState`'s in-memory session store so navigating away and reopening preserves the newly sent turn until exit.
   - `session.interrupt` cancels the active demo streaming coroutine and emits a clean terminal `message.complete`.
   - `session.create`, `session.title`, `session.archive`, `session.delete`, `session.undo`, `session.mutate`, `complete.slash`, `commands.catalog`, `session.context_breakdown`, `session.export`, `model.options`, `usage.bars`, `session.account_usage` all return valid protocol JSON responses from `DemoGatewayState`.

5. **Agents Studio Surfaces (`Agents`, `Rooms`, `Models`, `Tools`):**
   - `Agents`: 4 seeded profiles, `SOUL.md` view + in-memory save, model/description edit, approval rules (`GET /api/profiles/{name}/approval-rules` + local create/toggle/simulate).
   - `Rooms`: 1 seeded multi-bot room (`groups.list`, `groups.state`, `groups.log`, `groups.context`) with realistic turns between `default`, `research`, and `ops`; `groups.send` appends a simulated teammate reply.
   - `Models`: `model.options` + `/api/model/info` + `/api/model/auxiliary` + `/api/model/moa` + `/api/credentials/pool` (redacted placeholders only) + `usage.bars` (clean demo quota rings).
   - `Tools`: `/api/skills` (4 demo skills + view content + local toggle), `/api/tools/toolsets` (toggleable in memory), `/api/dashboard/plugins/hub` (includes `hermes-genui` and `kanban` enabled), `/api/mcp/servers` + `mcp.servers.status` (2 simulated connected demo MCP servers).

6. **Routines Hub (`Routines`, `Blueprints`, `Inbox`, `Kanban`):**
   - `Routines` (`/api/cron/*`, `/api/triggers/*`): 3 seeded cron jobs across profiles with run history (`GET /api/cron/jobs/{id}/runs`), delivery targets, plus 2 seeded event triggers with delivery history. Pause/resume, manual trigger, and test trigger update in-memory demo state and return clean 200 responses.
   - `Blueprints` (`/api/cron/blueprints`): 3 curated blueprints; instantiating creates an in-memory demo cron job.
   - `Kanban` (`/api/plugins/kanban/*`): 1 demo board (`slug = "demo-sprint"`) with workflow columns (`todo`, `ready`, `running`, `review`, `done`) and 5-6 tasks distributed across columns, with task detail, comments, and run logs. Creating, moving, commenting, and updating tasks persist in memory for the demo session.
   - Gateway `inbox.list` / `inbox.read` RPCs return routine execution summaries consistent with Unified Inbox.

7. **Unified Hermes Inbox (`HermesInboxWorkspace`):**
   - Seeded directly into Room on demo entry AND mirrored in `DemoInboxBackend` (`https://inbox.demo.hylo.invalid`):
     - `InboxServerEntity(machineId = "__hylo_demo__", serverUrl = "https://inbox.demo.hylo.invalid", deviceId = "demo-device", deviceName = "Offline Demo", lastSyncRev = 10L, rulesVersion = 1, lastSyncedAtEpochMs = nowMs)`.
     - 6 seeded `InboxItemEntity` rows (with `hasFullBody = true` and rich Markdown bodies) covering every One Door filter chip:
       - 2 unread `lane = "delivery"` items (`category = "digest"` and `category = "briefing"`).
       - 1 unread `lane = "results"`, `attention = true` item (`status = "warning"` or `"needs_attention"`).
       - 1 `lane = "results"` item with artifact/file metadata in `extraJson` so the **Files** filter chip returns a match.
       - 1 `lane = "results"`, `source = "kanban"` item so the **Kanban** filter chip returns a match.
       - 1 `lane = "activity"` item so the read-neutral **Activity** view is populated.
     - 3 `InboxJobRuleEntity` rows, 2 `InboxScheduleEntity` rows (quiet hours + daily digest slot), and 3 `InboxNotificationEventEntity` rows so the Notification Control Plane pane renders realistic data.
   - Item read/star/archive/snooze/mark-all-read/FTS4 search work natively through Room + `DemoInboxHttpRouter` with zero pending-mutation errors and zero network traffic.

8. **Host Control Plane Tabs (`Workspace`, `Runtime`, `Config`, `Ops`):**
   - `Workspace`:
     - `Files` (`/api/fs/*`, `/api/files/*`): virtual demo workspace root `/home/demo/project` with realistic tree (`README.md`, `config.yaml`, `docs/architecture.md`, `src/pipeline.py`). Viewing and editing files updates in-memory state cleanly.
     - `Git` (`/api/git/*`): clean repo status on branch `main`, 1 modified file with unified diff (`/api/git/review/diff`), 2 local branches, 1 worktree, and 1 sample PR entry.
   - `Runtime`:
     - `Subagents` (`subagent.roster`, `subagent.list`, `subagent.tail`, `delegation.status`): 2 sample subagents (1 completed, 1 idle) with readable tail logs.
     - `Processes` (`process.list`, `agents.list`): 2 sample background entries.
     - `Memory` (`/api/memory/*`): memory provider status, 3 sample learning graph nodes (readable/editable in memory), curator status.
     - `Browsers` (`/api/browser/sessions`): returns empty/demo descriptor list; attempting to open a live stream triggers `BrowserStreamClient`'s calm simulated-in-demo notice.
   - `Config`:
     - `Settings` (`/api/config/schema`, `/api/config`, `/api/config/issues`): representative schema fields + current demo values + zero critical issues.
     - `YAML` (`/api/config/raw`): clean sample `config.yaml`; saving returns 200 OK with simulated notice.
     - `.env Secrets` (`/api/env`): 2 obviously synthetic placeholder keys (`DEMO_GATEWAY_MODE`, `DEMO_MODEL_PROVIDER`) with zero real credentials; reveal returns `"demo-placeholder-not-a-secret"`.
   - `Ops`:
     - `Analytics` (`/api/analytics/usage`): populated 7d/30d token and cost series so charts render cleanly.
     - `Logs` (`/api/logs`): 15+ realistic timestamped gateway log lines supporting level and search filtering.
     - `Maintenance` (`/api/update/check`, `/api/ops/doctor`, `/api/ops/security-audit`, `/api/ops/actions/{name}`): reports Hermes up-to-date, Doctor and Security Audit immediately resolve to completed simulated output on first poll (`running = false`, clean pass summary).

9. **Safe Handling of Destructive & Host-Mutation Actions:**
   - **Delete demo host** (`StudioDeckViewModel.removeMachine("__hylo_demo__")`): delegates directly to `DemoModeController.exitDemoMode()`, wiping all demo rows and returning cleanly to `OnboardingScreen`.
   - **Privileged / destructive host mutations** (`PUT /api/config/raw`, `POST/DELETE /api/env`, `POST /api/update/start`, `POST /api/memory/reset`, `DELETE /api/profiles/{name}`, `POST /api/git/push`, `POST /api/git/pr`, `DELETE /api/files`, `process.kill`, approval/connection prompts): never error with HTTP 500 and never execute real host operations. Either apply harmless in-memory demo state or return HTTP `200 OK` with a brief factual message (`"Simulated in offline demo mode."`, final phrasing governed by `DIRECTION`).

---

### D4. Entry, Persistence, Clean Exit & Anti-Mixing Invariants

#### 1. Entry Flow (`OnboardingScreen` -> `DemoModeController.enterDemoMode()`)
- `OnboardingScreen` exposes a secondary offline demo action (exact label, placement, and `testTag` governed by `DIRECTION`, e.g., `"Try demo"`).
- **Visibility rule:** Show `"Try demo"` ONLY on first-run onboarding (`onNavigateBack == null`, i.e., when no real machine is paired). Hide it when onboarding is opened as an overlay (`AddNewMachine` or `ReauthMachine`) so users with real gateways never mix demo data with real hosts.
- `DemoModeController.enterDemoMode()` (serialized under a `Mutex`):
  1. Cancel any active onboarding probes/PKCE/Nous Portal jobs.
  2. Call `gatewaySessionEngine.disconnect()`.
  3. Reset `DemoGatewayBackend` and `DemoInboxBackend` in-memory stores to their clean deterministic seed.
  4. Enable fail-closed network isolation FIRST: `demoModeState.setActive(true)` (writes synchronous `SharedPreferences` + `AtomicBoolean`) and `preferencesRepository.setDemoModeActive(true)`.
  5. Seed Room atomically inside `database.withTransaction { ... }` (machine, 4 profiles, 5 session summaries, transcript caches, folder/tag, inbox server, 6 inbox items, 3 job rules, 2 schedules, 3 notification events).
  6. Explicitly do **not** call `preferencesRepository.markPostConnectionPermissionPromptPending()` (so reviewers are not interrupted by Android notification/battery setup banners during review).
  7. Call `gatewaySessionEngine.connect(machineId = DemoModeConstants.DEMO_MACHINE_ID, force = true)` and emit `OnboardingEffect.Completed(DemoModeConstants.DEMO_MACHINE_ID)`.

#### 2. Persistence Across Process Death / App Restart
- If the app process is killed while in demo mode and relaunched:
  1. `DemoModeState` reads `"hylo_demo_mode"` `SharedPreferences` synchronously in its constructor BEFORE any network call or WorkManager task runs -> fail-closed network barrier is active immediately.
  2. `HyloDatabase` already contains the seeded `__hylo_demo__` machine, profiles, sessions, transcripts, and inbox rows; `MainActivity` sees `hasPairedMachine == true` and boots directly into `StudioDeckShell` with the persistent calm Demo Mode indicator visible.
  3. `DemoGatewayBackend` and `DemoInboxBackend` lazily initialize their deterministic in-memory seed on first request after process restart.
  4. `HyloApplication.onCreate()` checks `demoModeState.isActive` and skips `HyloBackgroundSyncScheduler.reconcile(..., true)` / `reconcileKeepAliveFromPreferences()` while in demo mode.

#### 3. Clean One-Tap Exit (`DemoModeController.exitDemoMode()`)
- Reachable from three in-app locations (ensuring clear discoverability and a clean revoke path for the enabled demo state):
  1. Persistent calm offline demo banner/pill inside `StudioDeckShell` (`"Exit demo"` action, exact design in `DIRECTION`).
  2. `MachineDiagnosticsSheet` (Manage Hosts sheet: `"Exit demo & connect gateway"` / removing the demo machine).
  3. `AppSettingsScreen` (top demo section when `isDemoModeActive == true`).
- `DemoModeController.exitDemoMode()` (serialized under the same `Mutex`, fully idempotent):
  1. `gatewaySessionEngine.disconnect()` (closes `DemoGatewayWebSocket` and cancels any in-flight simulated streaming coroutine).
  2. `gatewaySessionEngine.clearMachineWatermarks(DEMO_MACHINE_ID)`.
  3. `liveUpdateManager.clearMachineState(DEMO_MACHINE_ID)`.
  4. `genUiBoardRepository.clearMachine(DEMO_MACHINE_ID)` (new helper method removing cached `GenUiBoardStateHolder`s and cancelling pending debounced `PUT` jobs for that machine).
  5. Wipe ALL demo Room rows inside a single transaction (do not rely solely on `ON DELETE CASCADE` in case a test driver omits pragma):
     - `hermesInboxDao`: `clearPendingMutations`, `deleteAllItemsForMachine`, `deleteSeenDeliveriesForMachine`, `deleteJobRulesForMachine`, `deleteSchedulesForMachine`, `deleteNotificationEventsForMachine`, `deleteServer` (all scoped to `DEMO_MACHINE_ID`).
     - `chatOrganizationDao`: delete folders, tags, and cross-refs for `DEMO_MACHINE_ID` (add `deleteAllForMachine(machineId)` queries if not present).
     - `sessionTranscriptCacheDao`: delete cached transcripts for `DEMO_MACHINE_ID`.
     - `pendingSubmissionDao`: delete pending submissions for `DEMO_MACHINE_ID`.
     - `sessionSummaryDao`: delete session summaries for `DEMO_MACHINE_ID`.
     - `agentProfileDao`: delete profiles for `DEMO_MACHINE_ID`.
     - `machineDao`: `deleteById(DEMO_MACHINE_ID)`.
  6. Wipe ALL demo DataStore, cache, and widget residue:
     - `chatDraftsRepository.clearDraftsForMachine(DEMO_MACHINE_ID)`
     - `messageFavoritesRepository.clearForMachine(DEMO_MACHINE_ID)`
     - `routineTemplatesRepository`: clear any demo-prefixed templates (`id.startsWith("demo-")`) if seeded (prefer keeping global user templates untouched and not seeding global DataStore templates).
     - `preferencesRepository.clearLastActiveSession(DEMO_MACHINE_ID)`
     - `preferencesRepository.clearPinnedTodayBoard()` (clears `pinnedTodayBoardId`, `pinnedTodayBoardProfile`, `cachedLivingBriefJson`)
     - `preferencesRepository.clearAllChatDisplayOverrides()`
     - `preferencesRepository.clearAllRoutineAlertOverrides()`
     - `WidgetInboxCache.clearMachine(context, DEMO_MACHINE_ID)` + `HyloWidgetUpdater.refreshAllWidgetsAsync(context)`
     - `credentialVault.deleteCredentials(DEMO_MACHINE_ID)` + `credentialVault.deleteInboxCredentials(DEMO_MACHINE_ID)` (defensive no-op)
  7. Reset `DemoGatewayBackend.reset()` and `DemoInboxBackend.reset()`.
  8. Clear demo flags LAST (so network stays fail-closed until all demo jobs/streams are terminated):
     - `preferencesRepository.setDemoModeActive(false)`
     - `demoModeState.setActive(false)`
  9. Dismiss any open shell sheets/settings overlay (`StudioDeckViewModel` resets local overlay state to `TopLevelDestination.CHATS`). Because `machines` is now empty, `MainActivity` / `HyloAppRoot` automatically transitions cleanly to `OnboardingScreen` with zero residue.

#### 4. Anti-Mixing Guard (Real Gateway vs. Demo Mode)
- Demo data and real gateway data MUST NEVER coexist in `hylo.db` or the UI:
  - In `StudioDeckViewModel.requestAddMachine()`: if `uiState.value.isDemoModeActive`, do NOT open `OnboardingOverlayRequest.AddNewMachine` over the demo workspace; instead surface the exit-demo action (or invoke `exitDemoMode()` after confirmation per `DIRECTION`) so demo data is wiped before real onboarding begins.
  - In `OnboardingViewModel.persistMachineAndConnect(...)`: belt-and-suspenders guard checks `if (demoModeState.isActive || machineDao.getMachineById(DEMO_MACHINE_ID) != null)` and calls `demoModeController.exitDemoMode()` BEFORE `machineDao.upsertAsPrimary(entity)`.
  - In `StudioDeckViewModel.onOnboardingComplete()`: only call `preferencesRepository.markPostConnectionPermissionPromptPending()` when `!demoModeState.isActive` (real gateway connections only).

---

### D5. Play Store & Flavor Scope

1. **Flavor Parity (`play` and `foss`):**
   - Offline Demo Mode is compiled and enabled identically in **both** `play` and `foss` flavors (zero flavor-specific divergence to test or maintain).
   - `play` flavor MUST keep `ENABLE_KEEP_ALIVE_FGS = false` and **zero** occurrences of `FOREGROUND_SERVICE_REMOTE_MESSAGING` (and zero `FOREGROUND_SERVICE`) in `app/src/play/AndroidManifest.xml` and merged manifests.
2. **Version Bump (`app/build.gradle.kts` & `docs/play-store/PLAY_STORE_SUBMISSION.md`):**
   - Bump `versionCode` from `41` -> `42`.
   - Bump `versionName` from `"1.20.2"` -> `"1.21.0"`.
   - Update `docs/play-store/PLAY_STORE_SUBMISSION.md` header to `v1.21.0` / `versionCode 42`, add a brief `v1.21.0` release note bullet for Offline Demo Mode, and replace Section 5 (**App Access / Sign-in details**) with exact `<= 500` character Play Console instructions.
3. **Play Console Sign-in Details Copy (<= 500 chars; 421 chars exact):**
   > Note: `DIRECTION-offline-demo-mode.md` MUST verify the quoted button labels below match its final UI copy verbatim.
   ```text
   No account, server, or network connection is required to review Hylo.

   1. Launch Hylo. On the "Link your gateway" screen, tap "Try demo".
   2. Explore all hubs offline: Chats (Markdown, code, LaTeX, interactive GenUI board), Agents, Routines/Kanban, Unified Inbox, and Host tabs.
   3. Send any chat message to test simulated streaming replies.
   4. Tap "Exit demo" in the demo banner to clear all demo data and return to setup.
   ```
   - Character count: `421 / 500` characters (leaves 79 chars of headroom if `DIRECTION` adjusts button wording slightly).
   - In Play Console -> **App content -> App access**, select **"All functionality is available without special access"** OR if Play Console still requests sign-in instructions because of the initial gateway link screen, select **"All or some functionality in my app is restricted"**, choose **"No sign-in required / Demo mode"**, and paste the exact 4-step instructions above.
4. **Docs Scope:**
   - Update `docs/play-store/PLAY_STORE_SUBMISSION.md` (required).
   - Do NOT bloat `README.md` or `CHANGELOG.md` beyond a concise `v1.21.0` entry if the coder updates release notes; keep changes minimal.

---

### D6. Owned File List, Host Constraints & Verification Matrix

#### Owned Files (Verified Against Repository Disk)

**New files (`NEW`):**
1. `core/network/src/main/kotlin/app/pixelmark/hylo/core/network/demo/DemoModeConstants.kt` (`NEW`) - sentinel machine ID, `.invalid` hosts, sentinel token, helper predicates.
2. `core/network/src/main/kotlin/app/pixelmark/hylo/core/network/demo/DemoModeState.kt` (`NEW`) - synchronous `SharedPreferences` + `AtomicBoolean` + `StateFlow<Boolean>` fail-closed active flag.
3. `core/network/src/main/kotlin/app/pixelmark/hylo/core/network/demo/DemoOfflineBlockedException.kt` (`NEW`) - typed `IOException` thrown by fail-closed guards.
4. `core/network/src/main/kotlin/app/pixelmark/hylo/core/network/demo/DemoBlockingDns.kt` (`NEW`) - `okhttp3.Dns` wrapper refusing all DNS resolution while `DemoModeState.isActive`.
5. `core/network/src/main/kotlin/app/pixelmark/hylo/core/network/demo/DemoGatewaySeedData.kt` (`NEW`) - deterministic seeded profiles, sessions, rich Markdown/LaTeX/thinking/tool transcripts, `d0000001` GenUI Living Board, rooms, models, skills/toolsets/plugins/MCP, cron jobs, triggers, blueprints, Kanban board, workspace files, git status/diff, runtime subagents/processes/memory, config schema/YAML/env placeholders, analytics/logs/maintenance, and canned streaming replies (content governed by `DIRECTION`).
6. `core/network/src/main/kotlin/app/pixelmark/hylo/core/network/demo/DemoGatewayBackend.kt` (`NEW`) - thread-safe mutable in-memory state store + HTTP JSON router (`handleHttpRequest`) + JSON-RPC 2.0 handler (`handleRpcFrame`) + cancellable streaming reply generator.
7. `core/network/src/main/kotlin/app/pixelmark/hylo/core/network/demo/DemoInboxBackend.kt` (`NEW`) - thread-safe in-memory Hermes Inbox state store + HTTP JSON router for `inbox.demo.hylo.invalid` + Room seed builders.
8. `core/network/src/main/kotlin/app/pixelmark/hylo/core/network/demo/DemoModeOkHttpInterceptor.kt` (`NEW`) - application-layer interceptor (index 0) routing `*.demo.hylo.invalid` in-memory and fail-closing all other hosts while active.
9. `core/network/src/main/kotlin/app/pixelmark/hylo/core/network/demo/DemoGatewayWebSocket.kt` (`NEW`) - `DemoAwareWebSocketFactory : okhttp3.WebSocket.Factory` + in-process `DemoGatewayWebSocket : okhttp3.WebSocket`.
10. `app/src/main/kotlin/app/pixelmark/hylo/demo/DemoModeController.kt` (`NEW`) - `@Singleton` orchestrating `enterDemoMode()` (Mutex-serialized seed + connect) and `exitDemoMode()` (disconnect + full Room/DataStore/GenUI/widget purge + reset).
11. `core/network/src/test/kotlin/app/pixelmark/hylo/core/network/demo/DemoNetworkIsolationTest.kt` (`NEW`) - fail-closed network, DNS, WebSocket, SSE, GenUI, and simulated streaming unit tests.
12. `app/src/test/kotlin/app/pixelmark/hylo/demo/OfflineDemoModeIntegrationTest.kt` (`NEW`) - Robolectric end-to-end tests covering onboarding entry, all hubs seeded, simulated chat streaming, WorkManager skip, clean exit zero-residue wipe, anti-mixing guard, and `play` manifest zero-FGS check.

**Existing files to modify (all verified existing on disk):**
1. `core/security/src/main/kotlin/app/pixelmark/hylo/core/security/EndpointSecurityValidator.kt` - add optional `isNetworkBlocked: () -> Boolean = { false }` constructor parameter + guard before `dnsResolver.lookup(...)` (keep existing `@Inject constructor()` / test constructor compatible).
2. `core/security/src/main/kotlin/app/pixelmark/hylo/core/security/di/SecurityModule.kt` - inspect/keep binding compatible (or pass block predicate if bound via `NetworkModule` / `EndpointSecurityValidator`).
3. `core/database/src/main/kotlin/app/pixelmark/hylo/core/database/prefs/HyloPreferencesRepository.kt` - add `isDemoModeActive: Boolean = false` to `UserPreferences`, `KEY_DEMO_MODE_ACTIVE`, `setDemoModeActive(Boolean)`.
4. `core/database/src/main/kotlin/app/pixelmark/hylo/core/database/dao/ChatOrganizationDao.kt` (and `SessionSummaryDao.kt`, `SessionTranscriptCacheDao.kt`, `PendingSubmissionDao.kt`, `AgentProfileDao.kt` only if any lacks a `deleteAllForMachine(machineId)` query) - ensure explicit per-machine delete queries exist for deterministic exit cleanup.
5. `core/network/src/main/kotlin/app/pixelmark/hylo/core/network/di/NetworkModule.kt` - provide `DemoModeState`, `DemoGatewayBackend`, `DemoInboxBackend`, `DemoModeOkHttpInterceptor`, `DemoBlockingDns`, `DemoAwareWebSocketFactory`; install interceptor at index 0 and wrap DNS in `provideOkHttpClient`; wire `DemoAwareWebSocketFactory` into `GatewaySessionEngine` and `BrowserStreamClientFactory`.
6. `core/network/src/main/kotlin/app/pixelmark/hylo/core/network/GatewaySessionEngine.kt` - add optional `webSocketFactory: WebSocket.Factory? = null` parameter (defaulting to `wsHttpClient`).
7. `core/network/src/main/kotlin/app/pixelmark/hylo/core/network/BrowserStreamClient.kt` - add optional `demoModeState: DemoModeState? = null` + `webSocketFactory: WebSocket.Factory? = null` and short-circuit `connect()` cleanly in demo mode.
8. `core/network/src/main/kotlin/app/pixelmark/hylo/core/network/TokenRefreshCoordinator.kt` - short-circuit `refresh()` for `DemoModeConstants.isDemoMachineId(machineId)`.
9. `core/network/src/main/kotlin/app/pixelmark/hylo/core/network/inbox/HermesInboxApiClient.kt` - default `dns` parameter to `baseOkHttpClient.dns` (preserving explicit test override).
10. `core/network/src/main/kotlin/app/pixelmark/hylo/core/network/inbox/HermesInboxSseClient.kt` - accept optional `demoModeState: DemoModeState? = null`, default `dns` to `baseOkHttpClient.dns`, and short-circuit `observeEvents()` for `inbox.demo.hylo.invalid` (emit `Connected` + `awaitCancellation()`) and fail-close non-demo hosts while active.
11. `core/genui/src/main/kotlin/app/pixelmark/hylo/core/genui/state/GenUiBoardRepository.kt` - add `clearMachine(machineId: String)` to cancel pending `PUT` jobs and evict cached `GenUiBoardStateHolder`s for a machine on exit/removal.
12. `app/src/main/kotlin/app/pixelmark/hylo/HyloApplication.kt` - inject `DemoModeState`; skip `HyloBackgroundSyncScheduler.reconcile(..., true)` and `reconcileKeepAliveFromPreferences()` while `demoModeState.isActive`.
13. `app/src/main/kotlin/app/pixelmark/hylo/coil/HardenedCoilImageLoader.kt` - pass `baseDns = sharedOkHttpClient.dns` into `PublicOnlyDns` (defense-in-depth alongside inherited index-0 interceptor).
14. `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/ChatLinkPreviews.kt` - inject `DemoModeState` (optional on `internal constructor`), short-circuit `fetchPreview()` when active, pass `baseDns = okHttpClient.dns` into `PublicOnlyDns`.
15. `app/src/main/kotlin/app/pixelmark/hylo/ui/inbox/HermesInboxRepository.kt` - inject Hilt's shared `OkHttpClient` and `DemoModeState` (keeping existing `internal constructor` intact), stop using private `defaultInboxOkHttpClient()`, supply in-memory `DEMO_SENTINEL_TOKEN` in `buildServerConfig` for `DEMO_MACHINE_ID`, and skip remote `revokeDevice` on `unpairServer(DEMO_MACHINE_ID)`.
16. `app/src/main/kotlin/app/pixelmark/hylo/system/sync/HyloBackgroundSyncWorker.kt` - return `Result.success()` immediately when `DemoModeConstants.isDemoMachineId(machine.machineId)` or `prefs.isDemoModeActive`.
17. `app/src/main/kotlin/app/pixelmark/hylo/system/notifications/InboxPushTransport.kt` - return no-op in `InboxSyncTrigger.enqueueMutationFlush` / `enqueueDeltaSync` for `DEMO_MACHINE_ID`.
18. `app/src/main/kotlin/app/pixelmark/hylo/system/notifications/HyloLiveUpdateManager.kt` - suppress OS notification posts and routine hydration polling for `DEMO_MACHINE_ID`.
19. `app/src/foss/kotlin/app/pixelmark/hylo/system/sync/HyloTeammateKeepAliveService.kt` - stop self immediately if primary machine is `DEMO_MACHINE_ID`.
20. `app/src/main/kotlin/app/pixelmark/hylo/ui/onboarding/OnboardingViewModel.kt` - inject optional `DemoModeController` / `DemoModeState` (keep existing `internal constructor`s compatible), add `enterDemoMode()`, and add anti-mixing guard in `persistMachineAndConnect()`.
21. `app/src/main/kotlin/app/pixelmark/hylo/ui/onboarding/OnboardingUiState.kt` - add `isEnteringDemo: Boolean = false` if needed for button loading guard.
22. `app/src/main/kotlin/app/pixelmark/hylo/ui/onboarding/OnboardingScreen.kt` - add `"Try demo"` secondary button per `DIRECTION` (visible only when `onNavigateBack == null`).
23. `app/src/main/kotlin/app/pixelmark/hylo/ui/shell/StudioDeckUiState.kt` - add `isDemoModeActive: Boolean` derived property (`primaryMachine?.machineId == DEMO_MACHINE_ID || preferences.isDemoModeActive`) and demo banner/exit `StudioDeckTestTags`.
24. `app/src/main/kotlin/app/pixelmark/hylo/ui/shell/StudioDeckViewModel.kt` - inject optional `DemoModeController` (keep existing `internal constructor`s compatible), add `exitDemoMode()`, route `removeMachine(DEMO_MACHINE_ID)` to `exitDemoMode()`, guard `requestAddMachine()` and `applySystemReliabilityAction()` in demo mode, and skip `markPostConnectionPermissionPromptPending()` on demo entry.
25. `app/src/main/kotlin/app/pixelmark/hylo/ui/shell/StudioDeckShell.kt` - render calm persistent Demo Mode indicator bar/pill + confirmation/one-tap exit affordance per `DIRECTION`; adapt `MachineDiagnosticsSheet` for demo mode; wire exit action into `AppSettingsScreen`.
26. `app/src/main/kotlin/app/pixelmark/hylo/ui/settings/AppSettingsScreen.kt` - show demo status & `"Exit demo"` row when `isDemoModeActive == true`.
27. `app/src/main/kotlin/app/pixelmark/hylo/MainActivity.kt` - wire `onExitDemoMode` callback into `StudioDeckShell` and ensure `OnboardingScreen` receives `onTryDemo` when `onNavigateBack == null`.
28. `app/build.gradle.kts` - bump `versionCode = 42`, `versionName = "1.21.0"`.
29. `docs/play-store/PLAY_STORE_SUBMISSION.md` - update version header, release notes, and Section 5 (`Sign-in details` <= 500 chars matching exact `DIRECTION` labels).

#### Codebase Wiring Invariants (Mandatory for Coder)
- Preserve all existing `internal constructor` overloads on `OnboardingViewModel`, `StudioDeckViewModel`, `HermesInboxRepository`, `ChatLinkPreviewRepository`, `GatewaySessionEngine`, and `HyloLiveUpdateManager` so existing unit tests compile unchanged.
- Do not modify `HyloDatabase` version (`8`) or `core/database/schemas/`.
- Any new regex literal with `}` MUST escape `\}` for Android ART ICU compatibility.
- Keep `HyloBubbleChatActivity.kt` and dual `ChatThreadScreen` call sites in `StudioDeckShell.kt` compiling cleanly without signature breaks.

#### Required Unit & Robolectric Test Matrix

| Test ID | Test File | What It Proves |
| :--- | :--- | :--- |
| `T1` | `DemoNetworkIsolationTest` | **Zero Real Network / Zero DNS Leak:** Configure an offline `MockWebServer` (and a counting/failing delegate `Dns` + failing terminal `Interceptor`). Enable `DemoModeState`. Exercise `HermesGatewayRestClient.probeHost` against `MockWebServer`, `NousPortalClient.requestDeviceCode`, `ChatLinkPreviewRepository.fetchPreview`, `HardenedCoilImageLoader.createCallFactory`, `HermesInboxApiClient.getSummary` (non-demo URL), `HermesInboxSseClient.observeEvents` (non-demo URL), and `DemoAwareWebSocketFactory.newWebSocket` (non-demo URL). Assert `mockWebServer.requestCount == 0` AND delegate `Dns` invocation count == `0` AND every non-demo call fails closed with `DemoOfflineBlockedException` / blocked error. |
| `T2` | `DemoNetworkIsolationTest` | **Demo Gateway HTTP + GenUI Round-Trip:** With `DemoModeState.isActive == true`, call `probeStatus`, `mintWsTicket`, `listProfiles`, `getProfileSoul` + `updateProfileSoul`, `getGenUiBoard("d0000001")` + `putGenUiBoardState`, `listCronJobs`, `listCronBlueprints`, `listKanbanBoards` + `getKanbanBoard` + `createKanbanTask`, `listFsDirectory` + `readFsTextFile`, `getGitStatus`, `getConfigSchema`, `getRawConfigYaml`, `listEnvVars`, `getUsageAnalytics`, `getHostLogs`, `checkHermesUpdate`, `runHostDoctor`. Assert all succeed with HTTP 200, valid deserialized DTOs, zero real DNS/socket hits, and destructive mutations return safe simulated responses. |
| `T3` | `DemoNetworkIsolationTest` | **Simulated WebSocket Handshake & Streaming Chat Reply:** Connect `GatewaySessionEngine` to `DEMO_MACHINE_ID` via `DemoAwareWebSocketFactory` (`streamChunkDelayMs = 0L`). Assert transition to `ConnectionStatus.Connected`, `profiles.list` populated, `session.list` & `session.transcript` include `::blocks{id="d0000001"}` + reasoning + tool rows. Send `prompt.submit`, collect `GatewaySessionEngine.events`, assert `MessageStart` -> `ThinkingDelta` -> `ToolStart`/`ToolComplete` -> multiple `MessageDelta` chunks -> `MessageComplete`, and verify `session.transcript` retains the new turn. Also verify `session.interrupt` cancels an in-flight stream cleanly. |
| `T4` | `DemoNetworkIsolationTest` | **Demo Inbox HTTP & SSE Short-Circuit:** Exercise `HermesInboxApiClient` and `HermesInboxSseClient` against `https://inbox.demo.hylo.invalid` with a failing delegate `Dns`. Assert `sync()`, `getSummary()`, `getRules()`, `getJobs()`, `getNotifications()`, `mutateItem()` succeed in-memory and `observeEvents()` emits `HermesInboxSseEvent.Connected` and suspends cleanly until cancelled with `0` DNS/socket hits. |
| `T5` | `OfflineDemoModeIntegrationTest` | **Entry & Seeded Surfaces:** Invoke `DemoModeController.enterDemoMode()`. Assert `DemoModeState.isActive == true`, `UserPreferences.isDemoModeActive == true`, zero Keystore credentials written for `DEMO_MACHINE_ID`, Room contains 1 demo machine, 4 agent profiles, 5 sessions (pinned + recent + cron + archived), cached transcripts, 1 inbox server, 6 inbox items across `results`/`delivery`/`activity` (including unread digests + artifact file + Kanban), job rules, schedules, and notification events. |
| `T6` | `OfflineDemoModeIntegrationTest` | **Clean Exit Zero-Residue Wipe:** Starting from seeded demo mode plus user-created demo draft (`ChatDraftsRepository`), starred demo message (`MessageFavoritesRepository`), pinned today board pref, and cached GenUI holder, call `DemoModeController.exitDemoMode()`. Assert `DemoModeState.isActive == false`, `UserPreferences.isDemoModeActive == false`, `GatewaySessionEngine.connectionState == Disconnected`, **every** Room table has 0 rows for `DEMO_MACHINE_ID` (including `inbox_items_fts`), drafts/favorites/lastActiveSession/pinnedTodayBoard/GenUI holders are empty, and `hasPairedMachine == false` (returning `MainActivity` to `OnboardingScreen`). |
| `T7` | `OfflineDemoModeIntegrationTest` | **Anti-Mixing Guard:** While demo mode is active, verify `removeMachine(DEMO_MACHINE_ID)` cleanly exits demo mode, and persisting a real machine via `OnboardingViewModel` wipes `DEMO_MACHINE_ID` first so `machines` never contains both demo and real rows. |
| `T8` | `OfflineDemoModeIntegrationTest` | **WorkManager Skip:** Run `HyloBackgroundSyncWorker` via `TestListenableWorkerBuilder` when `DEMO_MACHINE_ID` is the primary machine (with failing real network). Assert worker returns `ListenableWorker.Result.success()` immediately with zero network attempts and zero inbox/gateway RPCs. |
| `T9` | `OfflineDemoModeIntegrationTest` | **Onboarding Entry & Shell Transition (Compose / Robolectric):** Verify `OnboardingScreen` renders `"Try demo"` (exact `DIRECTION` tag/label) on first run, hides it when `onNavigateBack != null`, and tapping it enters demo mode and transitions to `StudioDeckShell` with the persistent offline demo indicator visible and zero permission-prompt banner. |
| `T10` | Shell / Gradle Manifest Gate | **Play Flavor FGS Compliance:** Verify merged `playDebug` (and `playRelease` if built) manifest contains **zero** occurrences of `FOREGROUND_SERVICE_REMOTE_MESSAGING` and `FOREGROUND_SERVICE`. |

#### Required Red-Checks (`REDCHECK`)
Before reporting completion, the coder MUST execute and record both red-checks in completion metadata:
1. **Network Isolation Red-Check (`T1`):** Temporarily comment out the non-demo fail-closed throw in `DemoModeOkHttpInterceptor` (and/or `DemoBlockingDns`), run `DemoNetworkIsolationTest`, confirm `T1` fails (request reaches `MockWebServer` / delegate `Dns`), then restore and re-run green.
2. **Clean Exit Wipe Red-Check (`T6`):** Temporarily skip deleting one demo table (e.g., `inbox_items` or `chatDraftsRepository.clearDraftsForMachine`) in `DemoModeController.exitDemoMode()`, run `OfflineDemoModeIntegrationTest`, confirm `T6` fails on residual data assertion, then restore and re-run green.

#### Host / Memory Constraints & Exact Verification Commands (Aurora Linux)
1. Always export JDK 21 and Android SDK before Gradle:
   ```sh
   export JAVA_HOME=/home/jason/.jdks/ms-21.0.9
   export ANDROID_HOME=/home/jason/Android/Sdk
   export PATH="$JAVA_HOME/bin:$PATH"
   ```
2. Check available RAM with `free -h` first. Always run Gradle serially with `--no-daemon --max-workers=1 -Dorg.gradle.parallel=false`, and run `./gradlew --stop` immediately after verification:
   ```sh
   free -h
   ./gradlew :core:security:testDebugUnitTest --no-daemon --max-workers=1 -Dorg.gradle.parallel=false
   ./gradlew :core:database:testDebugUnitTest --no-daemon --max-workers=1 -Dorg.gradle.parallel=false
   ./gradlew :core:network:testDebugUnitTest --no-daemon --max-workers=1 -Dorg.gradle.parallel=false
   ./gradlew :core:genui:testDebugUnitTest --no-daemon --max-workers=1 -Dorg.gradle.parallel=false
   ./gradlew :app:testPlayDebugUnitTest --no-daemon --max-workers=1 -Dorg.gradle.parallel=false
   ./gradlew :app:testFossDebugUnitTest --no-daemon --max-workers=1 -Dorg.gradle.parallel=false
   ./gradlew :app:lintPlayDebug --no-daemon --max-workers=1 -Dorg.gradle.parallel=false
   ./gradlew --stop
   ```
3. Verify Play merged manifest carries zero `FOREGROUND_SERVICE_REMOTE_MESSAGING`:
   ```sh
   ! grep -rn "FOREGROUND_SERVICE_REMOTE_MESSAGING" app/build/intermediates/merged_manifest/playDebug/
   ```
4. Never run `adb` against physical devices and never connect to live Hermes instances.
