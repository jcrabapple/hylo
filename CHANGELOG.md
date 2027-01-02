# Changelog

All notable changes to Hylo are documented in this file.

## [1.24.0] - 2027-01-02

Minor release delivering a three-wave Hermes Agent Android experience upgrade covering top-level Inbox navigation, multi-channel session visibility, mobile layout/IME/rotation polish, contrast and TalkBack accessibility improvements, power-user memory/routing/cron/share/subagent workflows, and core reliability fixes.

### Added
- **Top-Level Inbox Hub & Navigation Badges (`TopLevelDestination`, `HyloInboxHubHost`, `StudioDeckShell`, `AppSettingsScreen`)**:
  - Promoted Hermes Inbox to a top-level navigation tab with an opt-in Settings toggle to hide it, plus unread/attention badges across bottom bar and wide navigation rail items.
- **Editable Built-in Memory Files (`HostControlViewModel`, `RuntimeAndMemoryPane`, `DemoGatewayBackend`)**:
  - Added tappable `MEMORY.md` and `USER.md` cards opening a sticky-header Markdown editor with inline dirty-draft discard protection and HTTP 404 create-on-save support, plus profile-scoped `"Reset Memory"` target selection.
- **Visual Cron Schedule Builder (`CronScheduleVisualBuilder`, `CronRoutinesPane`, `RoutinesViewModel`)**:
  - Added a `Visual | Expression` schedule editor supporting Interval, Daily, and Weekly modes with weekday chips, time presets, `-1h/+1h` & `-15m/+15m` controls, live human-readable preview, `@profile` selector on create, and preserved/editable `model` & `workdir` on existing jobs.
- **Universal `*/*` Share Sheet, Quick Intents & `hylo://connect` (`AndroidManifest`, `HyloSystemIntents`, `MainActivity`)**:
  - Expanded `ACTION_SEND` / `ACTION_SEND_MULTIPLE` to accept safe external `content://` files alongside images (capped at 4 each, rejecting internal package URIs), added `New chat` vs `Active chat` destination selection and quick-intent chips (`As-is`, `Summarize`, `Explain`, `Review`, `Extract tasks`), and added `hylo://connect?url=...` gateway pairing prefill.
- **Subagent Steering, Checkpoint Diff Preview, Context Focus & Network Reconnect (`ChatThreadViewModel`, `ChatSubagentTimeline`, `ChatThreadScreen`, `HyloNetworkMonitor`, `GatewaySessionEngine`)**:
  - Added inline `subagent.steer` messaging and child-session jumping in `SubagentInspectorSheet`, `rollback.diff` preview + `"Include manual user edits"` toggle in `CheckpointsSheet`, optional compression focus instructions in `ContextBreakdownSheet`, live `statusCaption` pill with polite announcements, and debounced `ConnectivityManager.NetworkCallback` reconnect on network recovery or Wi-Fi/cellular/Tailscale handoffs.

### Changed
- **Multi-Channel Bot Sessions & Remote Archive Sync (`ChatsHubViewModel`, `ChatsHubScreen`, `SessionAndPromptModels`)**:
  - Kept external channel sessions (Telegram, Discord, Slack, WhatsApp, etc.) visible inside their owning teammate with channel tags and a Channels filter, and synced server-reported `archived` state from `session.list` rows.
- **Uncapped Model Routing & Editable MoA (`ModelRoutingStudioPane`, `AgentsStudioViewModel`, `ChatModelEffortSheet`)**:
  - Removed the 12-item truncation in `RoutingModelPickerSheet` using a bounded `LazyColumn` with provider counts, added `"Reset"` to Auto on customized auxiliary slots, made MoA reference models editable (add, toggle, remove, validation when enabling MoA with zero enabled references), and added `"Show all N models"` expansion past 40 items in the chat model picker.
- **Drag-Only Conversation Minimap & Hardened On-Device TTS (`ConversationMinimapRail`, `HyloLocalTtsController`, `SpeechMarkdownSanitizer`)**:
  - Narrowed the conversation minimap to a drag-only `14.dp` rail with a Settings visibility toggle and hardened on-device Read Aloud TTS with `AudioFocusRequest`, pause/resume, deferred synchronous `onInit`, and richer LaTeX/table speech sanitization.
- **Full-Height SOUL/SKILL Editors & Adaptive Layouts (`AgentsStudioScreen`, `CapabilitiesStudioPane`, `LiveBrowserSheet`, `KanbanBoardPane`, `HermesInboxWorkspace`, `OnboardingScreen`, `GenUiCoreAndBoardHost`, `HtmlPreviewCard`)**:
  - Upgraded `SOUL.md` and `SKILL.md` editors with sticky actions, discard confirmation, and `autoCorrectEnabled = false`; fixed bottom-sheet and dialog IME insets; preserved rotation state for `LiveBrowserSheet`, Learning Graph, and Env key drafts (keeping SEC-03 secrets out of `SavedState`); tightened Kanban single-board chrome; auto-loaded full Inbox detail on wide screens; moved `LiveBrowserSheet` hand-back confirmation inside the `FLAG_SECURE` window; and raised snackbar clearances above selection/jump/reader docks.

### Fixed
- **Hermes Inbox Networking & Sync (`HermesInboxRepository`, `HermesInboxApiClient`, `HermesInboxSseClient`, `InboxTailscaleSecurityPolicy`, `DemoInboxBackend`)**:
  - Fixed `http://` LAN/Tailscale DI cleartext tagging, IPv6 MagicDNS validation, Hard DND targeting `/api/rules/dnd`, and quiet-hours/digest schedule server sync.
- **Gateway Protocol, Data Integrity & Cleanup (`GatewaySessionEngine`, `ServerRequestsModels`, `SessionAndPromptModels`, `ChatThreadViewModel`, `HostControlViewModel`, `EndpointSecurityValidator`, `DemoModeController`, `StudioDeckViewModel`, `RuntimeAndMemoryPane`)**:
  - Replied with `4404` `NOT_SHOWN` for unowned live server requests, parsed canonical `schedule`/`schedule_edit` approvals, fixed transcript image-only user reload and rewind branch targeting, removed inline-code `\u200B` copy/find corruption, added config schema input validation, fixed `:9120` `host:port` onboarding parsing, fixed Demo/removeMachine cleanup and primary promotion, fixed expired snooze display and duplicate Kanban actions on list rows, and resolved `liveProcessOutputs` by numeric `pid`.
- **Contrast, Dark-Mode HTML & Visual Parity (`GenUiDataBlocks`, `SafeHtmlAndDarkModeAdapter`, `AgentsStudioScreen`, `GroupRoomsStage`, `ArtifactSegmentedToggle`, `ExpressivePrimitives`)**:
  - Enforced WCAG AA (`>= 4.5:1`) composited contrast on GenUI heatmap cells across Light/Dark/AMOLED themes, extended `DarkModeHtmlAdapter` to handle `bgcolor=`, `<font color=>`, `#RGBA`/`#RRGGBBAA`, and `hsl()`/`hsla()` with WebView pinch-to-zoom, honored custom agent pigments/shapes and `Calmer Motion`, and fixed `ArtifactSegmentedToggle` selected ink.

### Accessibility
- **TalkBack Actions, Math Semantics & Touch Targets (`GenUiChartCanvas`, `GenUiInteractiveAndPlanBlocks`, `HermesInboxWorkspace`, `HyloLatexMath`, `VoiceDictationBar`, `ChatSettingsSubScreen`)**:
  - Added `CustomAccessibilityAction`s and `stateDescription` on GenUI charts and Inbox item cards, labeled GenUI form/parameter fields and sliders, switched 2D math block cards to `clearAndSetSemantics` so TalkBack announces only the formula description, added `Role.Button` + `OnClick` semantics on `VoiceMicTriggerButton`, and removed redundant switch-row descriptions.

## [1.23.0] - 2027-01-01

Minor release bringing comprehensive Material 3 Expressive design-system alignment, HCT-harmonized semantic color tokens, accessibility touch-target fixes, and ten major performance and concurrency optimizations across Hermes Inbox, chat streaming, Gateway RPCs, Room queries, and GenUI formulas (`#30`–`#48`).

### Added
- **HCT-Harmonized Semantic Colors (`HyloSemanticColors`, `LocalHyloSemanticColors`, `HyloPaletteEngine`, `HyloExpressiveTheme`)**:
  - Added an immutable 13-role `HyloSemanticColors` token set harmonized toward `colorScheme.primary` (with diff-removed pinned to `PinnedErrorSeed` `#BA1A1A`), WCAG AAA/AA contrast verified across Light, Dark, and AMOLED modes, and smoothly animated inside `HyloExpressiveTheme`. Removed all 28 hardcoded semantic `Color(0x...)` literals across chat and inbox UI files (`#48`).
- **Expressive Pull-to-Refresh Wrapper (`HyloPullToRefreshBox`)**:
  - Added `HyloPullToRefreshBox` in `:core:designsystem` with the morphing M3 Expressive contained loading indicator and merged TalkBack progress semantics, migrating all 6 refreshable screens (`#42`).
- **Shared Motion Helpers & Audit Guard (`HyloMotion`, `HyloMotionAuditTest`)**:
  - Added `spatialPillSpecs()`, `disclosureEnter/Exit()`, and `accordionEnter/Exit()` backed by `MaterialTheme.motionScheme` with `Calmer Motion` fallbacks, eliminated all 8 motion-system bypasses, and added automated source audit checks (`#44`).
- **Native M3 `SegmentedListItem` & Rich Segmented Cards (`HyloSegmentedListDefaults`, `HyloSegmentedListGroup`, `HyloRichSegmentedCard`)**:
  - Adopted native Material 3 `SegmentedListItem` across standard interactive rows, toggle/radio rows, and bottom-sheet action menus, and aligned rich multi-control `LazyColumn` cards to `16.dp` outer / `4.dp` inner radii across 20 screens, deprecating `HyloGroupedRowContainer` (`#47`).

### Changed
- **Full 48-Role `ColorScheme` Transitions (`HyloExpressiveTheme`)**:
  - Animated all 48 `ColorScheme` roles (including `scrim`, inverse surface roles, and fixed roles) in `animateHyloColorScheme` so overlays, snackbars, and tooltips transition smoothly across theme, agent-seed, and AMOLED changes (`#43`).
- **Normative 9-Step Shape Scale (`HyloShapeTokens`, `HyloShapeScaleGuardTest`)**:
  - Snapped all off-scale `RoundedCornerShape` calls, container defaults, and `outerRadius`/`innerRadius` overrides to the 9-step `HyloShapeTokens` scale, backed by a static regression guard (`#45`).
- **Typography Scale Alignment (`HyloTypography`, `TypographyScaleAuditTest`)**:
  - Removed all 42 literal `fontSize = N.sp` overrides across chat and GenUI sources, mapping text elements onto the 30-style `MaterialTheme.typography` scale with an automated audit guard (`#46`).
- **Expressive Loading & Menu Wrapper Migration (`DiagramBlockCard`, `HtmlPreviewCard`, `UserProfileEditorSheet`, `WorkspaceFilesGitPane`, `GenUiCoreAndBoardHost`, `GenUiInteractiveAndPlanBlocks`)**:
  - Migrated the remaining 7 raw `CircularProgressIndicator` and `DropdownMenu`/`DropdownMenuItem` sites to `HyloLoadingIndicator`, `HyloSegmentedDropdownMenu`, and `HyloSegmentedMenuItem` (`#41`).

### Accessibility
- **48dp Minimum Touch Targets (`ChatThreadScreen`, `ChatSubagentTimeline`, `ChatModelEffortSheet`)**:
  - Restored `48.dp` (`HyloMotion.MinimumTouchTarget`) touch targets on find-in-chat Previous/Next/Close buttons, the subagent Stop button, and the model picker favorite star button (`#40`).

### Performance
- **Hermes Inbox Projections, SQL Filtering & Room v10 (`MIGRATION_9_10`, `HermesInboxDao`, `HermesInboxRepository`, `HermesInboxViewModel`)**:
  - Upgraded Room to schema v10 adding indexed `effectiveSortSec`, materialized `diffAddedN`/`diffRemovedN`, composite indices, lightweight `InboxItemListRow` projections omitting large bodies/JSON blobs, SQL-level filtering + FTS4/LIKE search, and incremental load-more windows (`#39`).
- **Frame-Paced Chat Delta Batching & O(1) Tail Caches (`ChatThreadViewModel`, `ChatModels`)**:
  - Coalesced rapid `MessageDelta`/`ReasoningDelta`/`ThinkingDelta` streams on a 16 ms frame interval with synchronous barrier flushes and added O(1) tail-update fast paths for `TimelineMessageIdCache` and `TimelineBoardOccurrenceCache` (`#38`).
- **Incremental Minimap Cache & Wide-Screen Streaming Isolation (`ConversationMinimapRail`, `ChatThreadScreen`, `StudioDeckShell`, `ChatsHubScreen`)**:
  - Cached minimap markers incrementally by item reference, gated `copyableText` joins while turns stream, and isolated wide-screen chat streaming state so `ChatsHubScreen` avoids recomposing per streamed token (`#32`).
- **Offloaded Gateway RPC Lifecycle (`GatewaySessionEngine`)**:
  - Offloaded full `sendRpc`, `catchUpSessionEvents`, authority handshake, and periodic ping lifecycles onto `ioDispatcher` with single-hop `awaitWithRpcTimeout` (`#36`).
- **Session Revision Cache & Parallel Bulk RPCs (`GatewaySessionEngine`, `GatewaySessionMutations`, `SessionSummaryDao`, `ChatsHubViewModel`, `RoutinesViewModel`)**:
  - Cached session revisions and execution generations in memory to eliminate redundant `revision_conflict` retries, added chunked `setArchivedForSessions` Room updates, and parallelized bulk archive/open/sync/undo RPCs with bounded concurrency (`#35`).
- **Concurrent Multi-Profile Roster Fetch & Single-Scan Merge (`ChatsHubViewModel`, `SessionSummaryDao`, `HyloWidgets`)**:
  - Overlapped primary and bounded sibling profile roster fetches, eliminated the duplicate `session_summaries` scan in `mergeProfileSync`, and consolidated home widget loading into a single query (`#37`).
- **Split Hermes Inbox Sync Locks & Coalesced SSE (`HermesInboxRepository`, `HermesInboxDao`)**:
  - Split per-machine outbox and delta-sync mutexes with stale-page `protectedIds` guards so user triage actions never stall behind delta pulls, and coalesced foreground SSE hints on a background dispatcher (`#34`).
- **Pure In-Memory Avatar Cache & Background I/O Offload (`UserAvatarStorage`, `HyloLiveUpdateManager`, `FileAttachmentSupport`, `ChatThreadScreen`, `ChatThreadViewModel`, `MainActivity`)**:
  - Eliminated Main-thread filesystem syscalls in avatar lookups and offloaded avatar decoding, bubble notification promotion, camera capture creation/cleanup, and share-image cleanup onto `Dispatchers.IO` (`#33`).
- **Cached Palette Engines & Shared Syntax Palette (`HyloPaletteEngine`, `HyloSyntaxPalette`, `HyloExpressiveTheme`, `MarkdownContent`)**:
  - Added bounded 64-entry LRU caches to `buildColorScheme` and `HyloSyntaxPalette.fromColorScheme`, and provided `LocalHyloSyntaxPalette` derived from `targetColorScheme` so palettes are not recomputed per animation frame (`#31`).
- **Pre-Parsed GenUI Formulas & Linear Tokenization (`GenUiFormulaEvaluator`, `GenUiInteractiveAndPlanBlocks`)**:
  - Fixed quadratic whitespace tokenization to linear O(L) scanning and pre-parsed calculator chart and simulation pile formulas with reusable variable maps (`#30`).

## [1.22.2] - 2027-01-01

Patch release fixing HTML digests, HTML chat previews, and offline diagrams failing with `net::ERR_HTTP_RESPONSE_CODE_FAILURE` (`data:text/html;charset=utf-8;base64,`) on modern Android System WebView builds.

### Fixed
- **Sandboxed Offline WebViews (`HardenedWebViewFactory`, `DiagramRenderer`)**:
  - Updated `HardenedWebViewFactory.shouldInterceptRequest` to allow local main-frame `data:text/html` document loads from `loadDataWithBaseURL` (plus `about:blank` during teardown) and safe inline raster `data:image/(png|jpeg|jpg|gif|webp|avif)` subresources, while continuing to return HTTP `403 Blocked` for all external/network, `file://`, `content://`, `blob:`, subframe `data:text/html`, and disallowed subresources.
  - Enabled `allowSvgDataSubresources = true` solely for `HeadlessWebViewDiagramRenderer` so offline sanitized SVG-to-PNG rasterization continues to work on Chromium WebView builds that route `data:` URLs through `shouldInterceptRequest`.

## [1.22.1] - 2027-01-01

Patch release fixing agent file attachments in chat so non-image files (such as `.xlsx` spreadsheets, PDFs, documents, CSVs, archives, and media) render as downloadable, openable, and shareable file cards instead of broken `"Generated media"` image placeholders.

### Fixed
- **Agent & Chat File Attachments (`MarkdownContent`, `ChatMediaGallery`, `GatewayMediaLoader`, `HermesGatewayRestClient`, `HermesGatewayWave6RestExtensions`, `ChatThreadScreen`)**:
  - Classified non-image `MEDIA:<path>` lines and non-image Markdown media references as `MdBlockNode.FileAttachmentBlock`, rendering `InlineFileAttachmentCard` with the real filename, file-type icon/badge, on-demand download, **Open** (`ACTION_VIEW` via `FileProvider` with Share fallback), **Save** (`MediaStore.Downloads` → `Downloads/Hylo`), and **Share** controls.
  - Added authenticated bounded binary download support (`GET /api/fs/download`, `GET /api/files/download`) with fallback to `GET /api/fs/read-data-url` (any base64 MIME type) and `GET /api/media`, SPA HTML fallback guards, tilde/absolute path scope retries, MIME inference for Office/spreadsheet/document formats, and `SEC-02` cross-origin blocking.
  - Added graceful fallback to `InlineFileAttachmentCard` when an extensionless gateway-local `MEDIA:` attachment fails raster image decoding, and made user-attached non-image chips in chat messages tappable to download and open.

## [1.22.0] - 2026-12-31

Feature release upgrading paired Hermes Inbox triage with cron run grouping, contextual bulk actions, 9:00 AM snooze presets with wake-aware ranking, and settle-older-on-open with 8s Undo, while consolidating Built-in Gateway Routine Inbox across the Inbox and Routines hubs with multi-profile fan-out, two-way archiving, and three-tier archived-state inference.

### Added
- **Paired Inbox Triage Upgrades (`HermesInboxWorkspace`, `HermesInboxViewModel`, `HermesInboxRepository`, `InboxItemReaderScreen`, `HermesInboxDao`, Room v9 `MIGRATION_8_9`)**:
  - Added `cron`-only `"N other runs"` grouping (default on), `Group by job` / `Newest` / `Oldest` toggles, and `Profiles ▾` per-profile unread counts.
  - Added client-side settle-older-on-open (strictly older + snooze guard) with an 8-second snapshot Undo Snackbar.
  - Added a contextual multi-select bulk selection dock (`Mark read`/`unread`, `Archive`, `Snooze`, `Select all`) clearing `LocalHyloFloatingBarInset`, backed by `KIND_BULK_ACTION` outbox persistence and HTTP 400/422 per-item snooze downgrade/fallback.
  - Extracted the shared 5-preset 9:00 AM `InboxSnoozePresetsMenu` (plus `Clear snooze`), added a non-color-only `"Back from snooze"` badge, and updated active feed ordering to wake-aware `MAX(tsEpochSec, wokeAtEpochSec)`.
  - Added an Archive-header-only read-only auto-archive status card gated on `autoArchiveDays` (`GET /api/settings/auto-archive`, `"Change on web"` / env-locked notice).
- **Built-in Gateway Routine Inbox Consolidation (`BuiltInGatewayInboxPane`, `RoutinesViewModel`, `CronRoutinesPane`, `GatewaySessionMutations`)**:
  - Extracted a single shared `BuiltInGatewayInboxPane` used by both unpaired Inbox and **Routines > Inbox**, removing the duplicate `InboxEntryCard`.
  - Wired `GatewayEvent.SessionsChanged` live refresh, multi-profile `inbox.list(limit=200)` fan-out with partial-failure retention and named failed-profiles banner, `[bot:...]` prefix stripping, search, `All`/`Unread`/`Archived` filters, 200-loaded cap note, `cron`-groupable `"N other runs"` drawer, and settle-older-on-open.
  - Added two-way Archive/Restore via shared 3-retry `mutateSessionArchiveWithRetry` (`-32601` fallback to `session.archive`), `SessionSummaryDao.setArchived` sync, running-item guard, and 8s Undo.
  - Added three-tier archived-state inference (`SessionSummaryDao` warm cache → `session.list(limit=200, scope="stored", picker=true)` → bounded `≤6` `session.info` probes with 15s TTL, `-32601` circuit breaker, and `4000` profile-omit cache).

### Changed
- **Offline Demo Mode Seed & Canonical RPCs (`DemoInboxBackend`, `DemoGatewayBackend`)**:
  - Expanded the paired demo inbox seed to 10 items (grouped `cron` run pair, woken, snoozed, and archived items with `autoArchiveDays = 14`).
  - Updated Demo Gateway to support canonical `session.info`, stateful `inbox.read`, and remove non-canonical `scope="archived"` handling.

## [1.21.0] - 2026-12-30

Feature release adding Offline Demo Mode (`"Try demo"` on first-run onboarding) with a fail-closed, zero-network demo transport and clean exit wipe.

### Added
- **Offline Demo Mode (`DemoModeController`, `DemoGatewayBackend`, `DemoInboxBackend`, `OnboardingScreen`, `StudioDeckShell`, `AppSettingsScreen`)**:
  - Added zero-network simulated Gateway and Hermes Inbox backends with seeded Chats, GenUI Living Board, Agents, Routines/Kanban, and Unified Inbox data, simulated streaming replies, and one-tap `"Exit demo"` wipe (`7040ee9..5675f7a`).
  - Updated Play Store submission docs (`PLAY_STORE_SUBMISSION.md`) with reviewer demo instructions.

## [1.20.2] - 2026-12-30

Patch release consolidating Hermes Inbox into a unified One Door feed with atomic unread counting, fixing persistent background pull-to-refresh spinners in the Chats Hub, and bundling Inbox sync, filter, and bulk-action correctness fixes.

### Changed
- **One Door Unified Inbox (`HermesInboxWorkspace`, `HermesInboxViewModel`, `InboxBindings`, `InboxItemReaderScreen`, `MainActivity`)**:
  - Replaced the nested `Inbox (N)` / `Digests (N)` / `Activity` lane rail with a unified `Inbox` feed (`All`, `Unread`, `Type: All ▾`, `Starred`, `More ▾` for `Attention` / `Snoozed` / `Archive`, removable active scope chips, and `Profiles ▾`) with zero unread counts on filter chips.
  - Moved `Activity` to a read-neutral header view with a back arrow, event count subtitle, no unread dots, and no mark-all-read action.
  - Consolidated `formatInboxSourceCategoryPill` to a single category-first label (`Digest`, `Report`, `Briefing`, `Kanban`, `Files`, `Routine`), removing duplicate `Digest · Digest` and `Digest · Report` labels.
  - Updated deep links (`OpenHermesInbox`) to clear stale search/profile/filter state and route `delivery`/`digests` into the unified Inbox filtered by `typeFilter = "digest"`.

### Fixed
- **Persistent Session List Refresh Spinner (`ChatModels`, `ChatsHubViewModel`, `ChatsHubScreen`, `BotModeChatsContent`, `ChatsHubLegacySessionListTest`)**:
  - Split `isManualRefreshing` (user pull-to-refresh only) from empty-state initial loading so background `SessionsChanged` refreshes run silently with a 1,200 ms debounce and cancel cleanly on manual refresh, disconnect, and machine switch.
- **Inbox Unread Counting, Lane Partitioning & Sync Correctness (`HermesInboxDao`, `HermesInboxRepository`, `RoutinesViewModel`, `HermesInboxDatabaseTest`, `HermesInboxRepositoryAndViewModelTest`)**:
  - Enforced a closed 3-way lane partition (`results | delivery | activity`) with no Room schema migration (stays v8) and replaced split unread flows with one atomic SQL `observeUnreadCounts` query over active `results + delivery` rows so the top badge always matches distinct unread items.
  - Scoped `markAllRead` to visible unread IDs using explicit `ids` payloads (chunked `<= 5000`), preventing server `filter={view:'results'}` from clobbering unread Digests.
  - Fixed `FILTER_FILES` to match `source='artifact'`, fixed expired snooze resurfacing with a live clock + `observeNextSnoozeExpiry` wakeup timer, added snooze guards to `observeStarredItems`, kept `availableProfiles` global via `observeDistinctProfiles`, normalized `collapseActivityLatestPerJob` keys, guarded optimistic local flags against pending mutations during delta sync and detail fetches, added incremental `rulesVersion` re-hydration (`lastSyncRev > 0`), purged `inbox_items` and `inbox_seen_deliveries` on unpair, and fixed unpaired `RoutinesViewModel.markInboxItemRead` count deltas.

## [1.20.1] - 2026-12-30

Patch release adding Google AI Ultra on-demand quota fetching and replacing the Routing Studio quota ring grid with a compact, grouped Account Quotas card.

### Added
- **Google AI Ultra On-Demand Quota Fetching (`ModelOptionsParams`, `ProviderUsageSummary`, `getModelOptions`, `AgentsStudioViewModel`, `Wave3AgentsAndCapabilitiesTest`)**:
  - Added `picker_usage` support on both JSON-RPC (`model.options`) and REST (`/api/model/options`) plus optional on-demand usage policy fields (`on_demand`, `unavailable`, `model_shares`, `display_mode`, `precision`, `warn_used_percent`, `danger_used_percent`, `show_unavailable`, `summary_label`).
  - Fetches live quotas in a non-blocking follow-up call whenever a provider declares `fetch_mode: on_demand` with empty `windows`, merging fresh usage without overwriting provider models or capabilities.

### Changed
- **Minimalist Grouped Account Quotas Card (`QuotaRingMetric`, `ModelRoutingStudioPane`, `AgentsStudioViewModel`)**:
  - Replaced the misaligned 84dp ring grid with a compact grouped card (`Account Quotas`) showing `% used` once in the header, aligned fixed-width labels, slim rounded progress bars, tabular-numeral percentages, and deduplicated reset dates.
  - Shows uncapped dollar balances (e.g., Nous Top-up) as single inline rows instead of misleading 100%-filled rings, honors provider warning thresholds (`80%` for Google AI Ultra, `85%` default) and decimal precision, surfaces unavailable on-demand providers honestly when `show_unavailable` is true, and removes duplicate `Total` / `Free` chrome already shown on the Nous Portal card below.

## [1.20.0] - 2026-12-27

Major feature, security, and performance release adding customizable user display names and profile pictures, local chat folders/tags and read-only Gateway project surfacing, in-chat find with Chats Hub query handoff, prompt rewind confirmation with branch-instead option, Hermes Inbox polish, WebView/SVG sanitization hardening, and background-offloaded transcript and link-preview pipelines.

### Added
- **Customizable User Display Name & Profile Picture (`HyloPreferencesRepository`, `UserAvatarStorage`, `UserProfileAvatar`, `UserProfileEditorSheet`, `AppSettingsScreen`, `ChatSettingsSubScreen`, `ChatThreadScreen`, `GroupRoomsStage`, `StarredMessagesSheet`, `HyloLiveUpdateManager`, `UserProfileCustomizationTest`)**:
  - Lets you set a custom display name and local photo avatar (photo picker with center-cropped 512px downsampling stored in app-private storage, with instant clear/reset) from **Settings → Profile** or **Chat & Reading Settings**, replacing the generic `"You"` label and person badge across chat prompts, outbox messages, bubble chats, group rooms, starred messages, and Android 16 Live Update notifications.
- **Local Chat Folders, Multi-Tags & Read-Only Gateway Project Surfacing (`:core:database` v8, `ChatOrganizationDao`, `ChatOrganizationSheets`, `ChatsHubViewModel`, `ChatsHubScreen`, `ChatsHubOrganizationTest`)**:
  - Upgraded Room database to version 8 (`MIGRATION_7_8`) with local hierarchical folders and multi-tags, single-session and bulk organization sheets, combined folder/tag/project filtering in the Chats Hub, and read-only Gateway project badge surfacing (`#29`).
- **In-Chat Find Bar & Chats Hub Query Handoff (`ChatFindSupport`, `ChatThreadViewModel`, `ChatThreadScreen`, `ChatsHubScreen`, `InChatFindBarTest`)**:
  - Added an in-chat find bar with live match counts, next/previous navigation, highlighted match focus pulse, incremental older-page history search, and automatic query handoff when opening a session from Chats Hub search (`#28`).
- **Prompt Rewind Confirmation & Branch Option (`ChatThreadScreen`, `FullWidthChatLayoutTest`)**:
  - Added a confirmation dialog before destructive prompt rewinds offering both **Rewind here** and a non-destructive **Branch instead** action (`#25`).

### Changed & Fixed
- **Hermes Inbox Polish (`HermesInboxViewModel`, `HermesInboxDao`, `HermesInboxApiClient`, `InboxNotificationChannels`)**:
  - Wired undo snackbar, unpair confirmation, and inline error recovery (`#22`), decoupled Inbox filter setters from lane state with Activity filter support (`#20`), and removed 9 orphaned methods and 1 unused DTO (`#24`).
- **Unified Artifact Card Chrome & Shared WebView Crash Recovery (`DiagramBlockCard`, `HtmlPreviewCard`)**:
  - Unified inline artifact card header chrome and shared `WebView` render-process crash recovery (`#21`).
- **Compose Material API Modernization (`ChatThreadScreen`, `ChatModelEffortSheet`, `ChatSubagentTimeline`, `ChatToolTimeline`, `MarkdownContent`)**:
  - Migrated deprecated Compose Material calls across the chat UI (`#26`).

### Security
- **XML Allowlist SVG Sanitizer & Gesture-Gated WebView Links (`DiagramSvgSanitizer`, `SafeHtmlSanitizer`, `HtmlPreviewCard`)**:
  - Replaced regex SVG sanitization with a strict XML allowlist serializer (`#18`), enforced user-gesture gating on WebView external links, and applied fixed-point HTML/SVG sanitization (`#19`).

### Performance
- **Background Transcript Mapping & Cache Writes (`ChatThreadViewModel`, `RoomTranscriptCacheTest`, `TranscriptOffloadBenchmarkTest`)**:
  - Offloaded transcript normalization/mapping to `Dispatchers.Default` and Room transcript cache writes to `Dispatchers.IO` (`#27`).
- **Fast-Path Async Link Previews (`ChatLinkPreviews`, `ChatLinkPreviewsTest`)**:
  - Added HTTPS fast-path validation, async URL extraction, and a bounded LRU cache for chat link previews (`#23`).

## [1.19.3] - 2026-12-25

Performance patch release parallelizing composite Living Board include and metadata fetches and eliminating redundant timeline Living Board scans during chat drafting and wait-timer ticks.

### Performance
- **Parallel Composite Living Board Loading (`GenUiBoardRepository`, `GenUiParallelBoardLoadTest`)**:
  - Overlaps `getBoardVersions` and `getBoardState` concurrently with nested `Include` resolution inside a structured `coroutineScope` (`#16`).
  - Replaces serial recursive include loading with a bounded level-by-level BFS prefetch (`Semaphore(6)`, max 24 fetches, max depth 6) plus deterministic synchronous AST expansion, reducing multi-level composite board latency from linear in include count to linear in include depth while preserving cycle guards, per-slot failure isolation, and early-exit cancellation.
- **Deduplicated Timeline State & Cached Board Occurrences (`ChatModels`, `ChatThreadViewModel`, `TimelineBoardOccurrenceCacheTest`, `ChatThreadViewModelTest`)**:
  - Deduplicates `(activeSessionId, timeline)` by reference equality in `ChatThreadViewModel`'s Living Board collector so unrelated UI mutations (draft keystrokes, 1-second wait timer ticks) trigger zero Living Board scans (`#17`).
  - Introduces thread-safe `TimelineBoardOccurrenceCache` with O(1) timeline short-circuiting and per-`AssistantTurn` reference caching across streaming updates and prepended transcript pages, wired through the `init` collector, `retainOccurrences` call sites, and `resetSessionScope()`.

## [1.19.2] - 2026-12-25

Patch release unifying paired scheduled routine alert controls onto Hermes Inbox job rules across Notification Settings, the Routines hub, and wide-screen workspaces.

### Changed
- **Unified Paired Routine Alerts (`JobRuleBottomSheet`, `NotificationSettingsSubScreen`, `RoutinesHubScreen`, `CronRoutinesPane`, `RoutinesWideWorkspace`, `PairedRoutineAlertsUnificationTest`)**:
  - Routes paired scheduled cron routine alert taps across Notification Settings, `CronJobCard`, and wide-screen `RoutineDetailPane` (2-pane and 3-pane) directly to `JobRuleBottomSheet` backed by Hermes Inbox rules, automatically building a default `MODE_FAILURES` draft when no cached rule exists yet.
  - Displays consistent synced Hermes Inbox mode and active temporary mute badges across Settings and Routines, and updates the paired Routines header alerts chip to reflect Hermes Inbox mute state and route to Hermes Inbox rules.
  - Collapses legacy local `RoutineNotificationMode` radio controls behind an expandable **Local fallback & event triggers** toggle when paired, while keeping **Routine approvals & prompts**, local event trigger overrides, and unpaired behavior unchanged.

## [1.19.1] - 2026-12-25

Patch release adding sandboxed inline HTML preview cards in chat messages and fixing clickable links and link preview URL extraction across agent responses.

### Added
- **Sandboxed Inline HTML Preview Cards (`HtmlPreviewCard`, `MarkdownContent`, `HtmlPreviewCardTest`)**:
  - Routes closed `html` / `htm` fenced code blocks and raw HTML blocks in chat messages to inline preview cards (`HtmlPreviewCard`) while keeping unclosed streaming fences as standard code blocks until complete.
  - Runs inline previews zero-JS, zero-cookie, and network-blocked (`SafeHtmlSanitizer` + `DarkModeHtmlAdapter`, strict zero-JS CSP, HTTP 403 request interception, `onRelease` WebView cleanup) with a `Preview` / `Code` segmented toggle, source copy, dark-mode `Light paper` toggle, and a fullscreen offline modal (`HtmlPreviewFullscreenDialog`) supporting offline sandboxed interactivity and gesture-gated external `http://`/`https://` link handoff.

### Fixed
- **Clickable Links & Clean Link Preview URLs (`MarkdownContent`, `ChatLinkPreviews`, `GenUiInlineText`, `StudioDeckShell`, `HyloBubbleChatActivity`)**:
  - Added bare `http://`/`https://` URL autolinking and inline `<a href="...">` / `<br/>` support in Markdown chat prose and GenUI inline text (excluding code spans and existing links) so agent response links are directly clickable and support long-press link actions.
  - Switched `extractPreviewableUrls` to CommonMark AST traversal and trimmed trailing Markdown formatting delimiters (`**`, `*`, `~`, `__`, unmatched brackets/punctuation) while rejecting invalid host characters so link preview cards no longer carry trailing `**` into browser launches.
  - Stabilized `LocalHyloUrlOpener` and `resolvedUrlOpener` across recompositions to avoid unnecessary `AnnotatedString` churn and pointer-input resets during link taps.

## [1.19.0] - 2026-12-25

Feature release adding offline inline Mermaid and SVG diagram cards in chat messages via a shared headless sandboxed WebView renderer and pure-Compose bitmap caching, complete with fullscreen pinch-to-zoom lightbox and PNG/SVG export.

### Added
- **Inline Mermaid & SVG Diagram Cards (`DiagramBlockCard`, `DiagramRenderer`, `MarkdownContent`, `DiagramBlockCardTest`)**:
  - Routes closed `mermaid` and `svg` fenced code blocks to pure-Compose inline diagram cards while keeping unclosed streaming fences as standard code blocks until complete (`#14`).
  - Bundles `mermaid@11.4.1` locally (`assets/diagrams/mermaid.min.js`) for fully offline rendering and documents its MIT notice in `THIRD_PARTY_NOTICES.md`.
  - Serializes renders offscreen through a single hardened headless `WebView` (`Mutex`, 5s timeout, 32 KB source cap, cookies/DOM storage/file/content access/network loads disabled, HTTP 403 request interception, strict CSP, `securityLevel: 'strict'`, `htmlLabels: false`) and sanitizes SVG output (`DiagramSvgSanitizer`) while caching rendered SVG + bitmap previews in an LRU cache (`DiagramRenderCache`) so zero `WebView` instances mount inside chat `LazyColumn`.
  - Adds `Diagram` / `Code` segmented toggle, source copy, error banner with `Retry` + code fallback, and a fullscreen `DiagramLightboxDialog` with pinch-to-zoom, pan, double-tap zoom, Save PNG to `Pictures/Hylo`, and Share PNG / Share SVG via `FileProvider`.

## [1.18.1] - 2026-12-24

UI polish and performance maintenance release balancing the Studio Deck top bar, batching Room inbox syncs and post-delta HTTP fetches, keeping inbox bindings and system status refreshes off the main thread, migrating chat clipboard copy actions to `LocalClipboard`, and removing unused Kotlin imports.

### Changed
- **Balanced & Centered Studio Deck Top Bar (`StudioDeckShell`, `StudioDeckShellTest`)**:
  - Moved the Chats mode-guide (`?`) button to the inner left beside the gateway host icon and moved Settings to the inner right beside the agent polygon avatar, matching all four top-bar controls at `40.dp` visual size (`48.dp` touch targets) with symmetrical title centering across compact and expanded viewports.
- **Chat Clipboard Migration (`ChatThreadScreen`, `ChatToolTimeline`, `ChatUxRefreshTest`)**:
  - Migrated chat message and tool output copy actions to Compose's modern `LocalClipboard` API (`#10`).

### Performance
- **Batched Room Inbox Upserts & Parallel Delta Fetches (`HermesInboxDao`, `HermesInboxRepository`)**:
  - Batched Room inbox upserts and parallelized post-delta HTTP fetches during inbox sync, backed by new repository, database, and sync benchmark tests (`#13`).
- **Remembered Inbox Bindings & Off-Main-Thread System Status (`InboxBindings`, `MainActivity`, `NotificationSettingsSubScreen`)**:
  - Memoized `InboxHubBindings` across recompositions and moved system notification/battery status refreshes off the main thread (`#12`).

### Maintenance
- **Unused Import Cleanup**: Removed unused Kotlin imports across 29 production files (`#11`).

## [1.18.0] - 2026-12-24

Offline resilience and UI refactoring release adding a bounded Room v7 transcript cache with stale-while-revalidate hydration, an offline cached-conversation banner, an explicit error/retry state for uncached threads, and a shared `NousDeviceCodeCard` composable across onboarding and model routing.

### Added
- **Bounded Room v7 Transcript Cache (`:core:database`, `SessionTranscriptCacheEntity`, `SessionTranscriptCacheDao`, `HyloDatabase`)**:
  - Upgraded Room database to version 7 (`MIGRATION_6_7`) with `session_transcript_cache` (composite primary key `(machineId, profileName, sessionId)`, `ON DELETE CASCADE` on `machines(machineId)`, and LRU access indexing).
  - Stores only the latest page of wire `StoredTranscriptRow` records plus optional title/model/cursor metadata (zero secrets or raw binary attachments) with transactional `getAndTouch` and per-machine LRU eviction (default cap: 30 sessions per machine).
- **Offline Hydration, Cached Banner & Explicit Retry State (`ChatThreadViewModel`, `ChatThreadScreen`, `ChatModels`, `StudioDeckShell`, `HyloBubbleChatActivity`)**:
  - Hydrates cached transcript rows immediately on `openExistingSession`, surfaces a non-blocking **Offline · Showing cached conversation** banner (`CachedTranscriptOfflineBanner`) with 1-tap **Refresh**, and automatically refreshes in place on gateway reconnect.
  - Replaces misleading empty-chat fallthrough on uncached load failures with an explicit `ChatTranscriptErrorStage` and **Retry** button (`retryLoadTranscript()`), while preserving silent auto-resume cleanup when both resume and transcript RPCs fail.

### Refactored
- **Shared Nous Portal Device-Code Card (`NousDeviceCodeCard`, `OnboardingScreen`, `ModelRoutingStudioPane`)**:
  - Extracted the duplicated Nous Portal device-code verification card into a single reusable `NousDeviceCodeCard` composable in `ui/common` with clipboard copy confirmation state, accessible 48dp touch targets, and dedicated unit tests (`NousDeviceCodeCardTest`).

## [1.17.0] - 2026-12-24

Feature release adding context-aware direct actions and general alert chats across Hylo's Inbox (supporting both paired `hermes-inbox` servers and the built-in Hermes Agent Gateway inbox), including pre-filled multi-board Kanban card creation from PR and alert items, 1-tap Kanban card jump, routine run/resume actions, and targeted + open-ended chat triggers.

### Added
- **Context-Aware Direct Inbox Actions (`InboxItemActions`, `InboxItemActionResolver`, `InboxCreateKanbanCardSheet`)**:
  - **PR & Stitch PR Alerts**: Automatically detects GitHub PR URLs and PR/Stitch alerts to surface **Open Kanban Card for PR** (pre-filled multi-board Kanban card creation sheet with PR #, URL, summary, assignee, High priority, and **Create** / **Create & Open**), **Open PR #N**, **Review PR #N in Chat**, and **Chat about this alert**.
  - **Kanban Run Alerts**: Surfaces **Open Kanban Card** jumping directly to `Routines → Kanban`, switching to the card's board, and opening its task detail sheet, plus **Unblock Task in Chat** on blocked/failed runs.
  - **Scheduler / Cron & Delegation Alerts**: Surfaces **Resume Routine** / **Run Routine Now** directly against matching host cron jobs, and **Open Source Chat** for delegation and chat-artifact items.
  - **Universal Alert Actions**: Every inbox item (including built-in Gateway routine deliveries) supports 1-tap **Create Kanban Card** and **Chat about this alert**.
- **Multi-Board Kanban Helpers (`RoutinesViewModel`)**:
  - Added `ensureKanbanBoardsLoaded()`, `openKanbanCardFromInbox(boardSlug, taskId)`, and `boardOverride` + `openAfterCreate` on `createKanbanTask(...)`.
- **Reader Strip, Dock Quick Button & Actionable Feed Card Pills (`InboxItemReaderScreen`, `HermesInboxWorkspace`, `RoutinesHubScreen`)**:
  - Added a scrollable **Quick actions** strip inside the Inbox Reader, a quick **Kanban** icon button + smart primary chat button in the floating bottom dock, and compact inline quick-action pills directly on actionable inbox cards.

## [1.16.1] - 2026-12-24

Usability and compatibility patch release making the out-of-the-box Hermes Agent Gateway Routine Inbox a clean, first-class default (with a 1-tap switcher even when paired) and supporting both single-use `hp_...` pairing codes and web-login master token exchange during Hermes Inbox server pairing.

### Fixed & Improved
- **First-Class Built-in Hermes Agent Inbox (`HermesInboxWorkspace`, `NotificationSettingsSubScreen`, `NotificationControlPlanePane`, `StudioDeckShell`)**:
  - Replaced the unpaired top promo card with a first-class **Routine Inbox** (`BuiltInGatewayInboxPane`) featuring pull-to-refresh, `All` / `Unread` filter pills, a calm empty state, and a subtle optional **Connect Server** header button + understated footer for users who run a separate `hermes-inbox` server.
  - Added a **Built-in Gateway inbox** switcher in the paired Inbox overflow menu (`⋮`) so paired users can view either inbox in 1 tap.
  - Streamlined **Settings → Notifications** when unpaired so built-in **Routines & Triggers** controls stay front-and-center without inactive server-only cards, placing a single optional **Hermes Inbox Server** connection card below.
  - Wired the **Chats** unread inbox strip to surface unread built-in Gateway routine deliveries automatically when not paired to a separate `hermes-inbox` server.
- **Web-Login Token Pairing (`HermesInboxApiClient`, `InboxPairingSheet`)**:
  - Updated `POST /api/devices/pair` to seamlessly support both single-use `hp_...` pairing codes (JSON body) and Hermes Inbox web login tokens (`Authorization: Bearer`, exchanged once server-side for a scoped revocable `hi_...` device token so the master token is never persisted on device).
  - Added `hermesinbox://pair` URI auto-parsing in the pairing code field as well as the URL field.

## [1.16.0] - 2026-12-24

Major feature release integrating native **Hermes Inbox** (v2.7+ parity) directly into Hylo per connected host, complete with a sandboxed HTML/Markdown digest reader, offline Room v6 + FTS4 caching, a full Notification Control Plane with 5 Android notification channels and per-job rules, unread inbox surfacing in Chats, 1-tap routine failure investigation, and flavor-isolated FOSS UnifiedPush (`ntfy`) RFC 8291 E2EE delivery.

### Added
- **Per-Host Hermes Inbox Foundation (`:core:security`, `:core:database`, `:core:network`)**:
  - Added per-machine Keystore storage (`HermesInboxVaultCredentials`) for inbox device tokens, optional Cloudflare Access service tokens, and P-256/HMAC push keys with automatic cascade purge on machine removal.
  - Upgraded Room database to v6 (`MIGRATION_5_6`) with 8 per-machine cascade-deleted tables including `@Fts4` full-text search (`inbox_items_fts`), offline mutation outbox, job rules, schedules, notification audit log, and delivery dedup.
  - Added `HermesInboxApiClient`, `HermesInboxSseClient`, `InboxTailscaleSecurityPolicy` (HTTPS-by-default with post-DNS RFC1918/Tailscale CGNAT guard and HTTPS-only `CF-Access` headers), and pure-JCA RFC 8291 `aes128gcm` + 49B HMAC wake-tickle crypto (`WebPushCrypto`).
- **Hermes Inbox Workspace, Sandboxed Reader & Pairing (`HermesInboxWorkspace`, `InboxItemReaderScreen`, `SafeHtmlAndDarkModeAdapter`, `InboxPairingSheet`, `HermesInboxRepository`, `HermesInboxViewModel`)**:
  - Added `Inbox | Digests | Activity` lanes with instant offline FTS4 search, swipe-to-Read and swipe-to-Archive, 2-pane `>= 840dp` tablet/foldable split reading, graceful unpaired fallback to Gateway routine runs, and `hermesinbox://pair` deep-link + paste pairing.
  - Added a sandboxed zero-JS, zero-cookie, network-blocked HTML/Markdown reader with strict HTML/CSS/URI sanitization, luminance-aware dark-mode adaptation, `Light Paper` and `Raw Source` toggles, collapsible `What Changed` run diff card, token/cost strip, snooze menu, and 1-tap `Discuss in Chat` / `Investigate Failure`.
- **Notification Control Plane & Per-Job Rules (`InboxNotificationChannels`, `NotificationControlPlanePane`, `JobRuleBottomSheet`, `NotificationSettingsSubScreen`)**:
  - Registered 5 dedicated Android notification channels (`inbox_critical`, `inbox_results`, `inbox_digests`, `inbox_alerts`, `inbox_silent`) with live OS blocked-channel detection and one-tap channel settings links.
  - Added Quick Mute (`1h` / `4h` / `Until 8 AM` / `Resume`), a 24h `Canvas` Quiet Hours & Digest timeline with preset/weekday editor, Breakthrough (`Critical` / `Failures` / `None`) and Hard DND controls, `Deliver Now`, Delivery Audit Log, and per-job class override + temporary mute sheets.
- **FOSS UnifiedPush E2EE & Shade Actions (`InboxPushTransport`, `InboxNotificationActionReceiver`, `FossUnifiedPushTransport`, `PlayInboxPushTransport`)**:
  - Added `evt-<id>` deduplicated private notifications with constant-time signed 3-button shade actions (`Mark Read`, `Archive`, `Snooze 1h`, `Mute 4h`) that persist offline-first and flush via `WorkManager`.
  - Added zero-dependency UnifiedPush (`ntfy`) broadcast transport with RFC 8291 `aes128gcm` E2EE and HMAC wake-tickle support strictly in the `foss` flavor while keeping the `play` flavor strictly SSE + `WorkManager` only.
- **Chats & Routines Deep Integration (`ChatsHubScreen`, `BotModeChatsContent`, `RoutinesHubScreen`, `CronRoutinesPane`, `StudioDeckShell`, `MainActivity`)**:
  - Added a compact unread inbox strip in Chats (Classic and Bot Mode) jumping directly to `Routines → Inbox`, plus 1-tap `Investigate in chat` on failed routine cards and per-job rule routing from routine alert buttons.

## [1.15.0] - 2026-12-24

UX polish and ergonomics release streamlining the Routines workspace (including adaptive 2-pane and 3-pane wide-screen layouts), adding stacked Markdown tables, link long-press actions, Email Draft handoff cards, full-screen Reading Mode, slide-to-capture composer gestures, on-demand full tool output loading, hardware keyboard shortcuts, and redacted diagnostic ZIP export.

### Added
- **Markdown Ergonomics & Email Draft Handoff Cards (`MarkdownContent`, `EmailDraftCard`, `ChatUrlOpener`)**:
  - Added a **Stacked / Table** layout toggle on GFM Markdown tables so wide tables can be read cleanly as stacked key-value cards on phones.
  - Added a long-press / secondary-click link options menu (**Open link**, **Copy URL**, **Copy link text**) plus safe `mailto:` link support without weakening `http://`/`https://` web URL filtering.
  - Added native M3E **Email Draft** cards for `email` / `email-draft` / `mailto` fenced blocks and `mailto:` links with one-tap `ACTION_SENDTO` mail-app handoff and clipboard copy.
- **Full-Screen Reading Mode, Slide-to-Capture & Hardware Keyboard Shortcuts (`ChatThreadScreen`, `ComposerCaptureGesture`, `ComposerKeyboardFix`, `StudioDeckShell`)**:
  - Added draft-preserving **Reading mode** (`BackHandler` + floating `Exit reading` pill) to hide chat chrome while reading long responses.
  - Added long-press `+` vertical slide-to-capture (`Camera`, `Photos`, `Files`, slide sideways to cancel) and numbered sequence badges (`1`, `2`, `3`) on multi-attachment thumbnails.
  - Added hardware keyboard shortcuts: `Ctrl+Enter` / `Cmd+Enter` to send, `Ctrl+.` / `Cmd+.` to toggle Reading Mode, and `Ctrl+B` / `Cmd+B` to toggle the wide navigation rail.
- **On-Demand Full Tool Output & Full Viewer (`ChatModels`, `ChatToolTimeline`, `ChatThreadViewModel`, `ChatThreadScreen`, `StudioDeckShell`, `HyloBubbleChatActivity`)**:
  - Propagated `rowId` and server truncation state onto `ToolCallItem` and added non-destructive on-demand `loadFullToolOutput` via `session.transcript`.
  - Capped long inline tool outputs with an **Open full view** trigger launching `FullToolOutputSheet` with line-wrap toggle and copy controls.
- **Wide-Screen 2-Pane & 3-Pane Routines Workspace (`RoutinesWideWorkspace`, `CronRoutinesPane`)**:
  - Added responsive 2-pane (`>= 840dp`) and 3-pane (`>= 1120dp`) Routines layouts displaying the routine list, full selectable details, and run history / trigger deliveries side-by-side.
- **Redacted Diagnostic ZIP Export (`DiagnosticLogExporter`, `AboutHyloSubScreen`)**:
  - Added a **Diagnostic logs** export flow in **Settings > About Hylo** with a pre-share privacy disclosure sheet, bundling app/device metadata and 256 KB UTF-8–clamped app-scoped logcat scrubbed via multi-pass secret/header/URL-userinfo/PEM/prompt redaction and `GatewayErrorMapper`.

### Changed
- **Streamlined Routines Screen (`CronRoutinesPane`, `EventTriggersSheet`)**:
  - Collapsed six stacked header/filter rows into a compact live-count header, borderless tonal `RoutinesSearchPill`, and a single unified tonal filter rail (scope, `Profiles ▾` dropdown with per-profile counts, and status filters), wrapped in `PullToRefreshBox` with tight M3E `3.dp` grouped card seams.
  - Upgraded `CronJobCard` and `EventTriggerCard` with structured schedule chips, `AgentPolygonBadge` profile indicators, humanized delivery targets (e.g. `Inbox: Digest`), capitalized status pills with dots, quiet silent-alert icon buttons, and borderless tonal actions.

## [1.14.0] - 2026-12-24

Feature and hardening release adding a dedicated local `AppSettingsScreen` with a persistent top-bar entry, introducing shared `HyloStatusBanner` and centralized `GatewayErrorMapper` recovery UX across workspace hubs, and deferring optional permission prompts until after gateway connection.

### Added
- **Dedicated Local `AppSettingsScreen` (`AppSettingsScreen`, `StudioDeckShell`, `StudioDeckViewModel`, `MainActivity`)** (`#6`):
  - Extracted local app preferences into a dedicated `AppSettingsScreen` reachable from a persistent top-bar entry, keeping `settingsSubScreen` hoisted in `StudioDeckUiState` / `StudioDeckViewModel` and routing `HyloSystemIntents.ANDROID16_SYSTEM_CATEGORY_KEY` directly to Android 16 system settings.
  - Cleared `settingsSubScreen` and `settingsErrorMessage` on destination switches, added `LiveRegionMode.Assertive` to settings error banners, and converted `AppModePreviewCard` to radio-button selectable semantics.
- **Shared `HyloStatusBanner` & Centralized `GatewayErrorMapper` (`HyloStatusBanner`, `GatewayErrorMapper`, `HubNoticeBanner`)** (`#7`):
  - Unified inline status, error, and recovery banners across workspace hubs, `AppSettingsScreen`, and `HyloBubbleChatActivity` with `INFO` contrast polish, Android `ClipboardManager` copy feedback, and `LocalHyloCalmerMotion` support.
  - Routed raw error paths (`testMcpServer`, `pollMcpOAuthFlow`, `GatewayEvent.Error`, `applyHermesUpdate`) through `GatewayErrorMapper` with actionable recovery controls such as `HubRecoveryAction.RETRY`, reconnect, and sign-in-again.

### Changed
- **Deferred Post-Connection Permission Prompt & Prioritized Probe Results (`OnboardingScreen`, `OnboardingViewModel`, `HyloPreferencesRepository`, `StudioDeckShell`)** (`#5`):
  - Deferred notification and battery optimization prompts from initial onboarding to a responsive post-connection `PostConnectionPermissionPromptBanner` with `App Info → Battery → Unrestricted` guidance, `POST_NOTIFICATIONS` permanent-denial fallback, `onSecondaryContainer` contrast, and TalkBack labels.
  - Prioritized gateway probe results during onboarding so probe errors and discovered authentication options scroll cleanly into view.

### Fixed
- **Onboarding, Settings & Error-Handling Hardening (`#5`, `#6`, `#7`)**:
  - Fixed a first-run unmount race in `OnboardingViewModel` by persisting `markPostConnectionPermissionPromptPending()` before `upsertAsPrimary(...)`, drained stale buffered `_effects` in `applyOverlayRequest`, and separated `probeErrorTopPx` / `probedAuthTopPx` scroll handling in `OnboardingScreen`.
  - Restored Bot Mode agent switching (`showAgentAvatar = !isBotModeChats`) on Agents, Routines, and Host, and serialized `applySystemReliabilityAction` with a `Mutex`, explicit `CancellationException` rethrow, `markStopRequestedAndStop`, and surfaced DataStore / scheduler errors.
  - Hardened `GatewayErrorMapper` secret, token, auth-header, URL userinfo, PEM, Python traceback, and single-line/multiline stack-frame redaction; tightened `isUserReadableDomainMessage` and `mapEndpointRejection`; and removed sensitive, `Activity` `Context`, and `ByteArray` captures from `UiState` retry closures.
  - Cleared stale `ChatsHubViewModel` notices on machine switch, preserved `onDeleted`/`onArchived` retry semantics, guarded blank `HubNoticeBanner` messages, and switched MCP/agent handlers to `runCatchingNonCancellation`.

## [1.13.1] - 2026-12-23

Maintenance and performance release ensuring chats started from a bot's teammate chip appear immediately in that bot's chat list, alongside incremental streaming Markdown delta parsing and cached timeline message fingerprints.

### Fixed
- **Teammate-Chip Canonical Chat Visibility (`CanonicalTeammateCoordinator`, `ChatsHubViewModel`, `ChatModels`, `SessionSummaryDao`, `AgentsStudioViewModel`)**:
  - Stopped filtering interactive 1-on-1 `"Bot Chat"` sessions out of each bot's chat list in `SessionCategoryClassifier.isBot` (while keeping external messaging/automated sources and `"Group:"` rooms hidden by default) and exempted each profile's `canonicalSessionId` from bot-category filtering across Classic Mode, Bot Mode, Bot Mode drill-down, and search.
  - Persisted newly created and resolved canonical teammate threads immediately into Room (`SessionSummaryDao`), protected each profile's active `canonicalSessionId` from `mergeProfileSync` roster pruning before a lazy session appears in `session.list`, and cleared stale `canonicalSessionId` pointers on explicit session deletion.

### Performance
- **Incremental Streaming Markdown Splitting & Sealed Delta Parsing (`MarkdownContent`)** (`#3`):
  - Added a stateful `IncrementalMarkdownSplitCursor` that scans only newly completed `\n`-terminated lines with zero-allocation index checks and parses only newly sealed Markdown deltas on `Dispatchers.Default`, with automatic full-reparse fallbacks for late reference-link definitions and non-monotonic edits or shrinks.
- **Incremental Timeline Message Fingerprint Cache (`ChatModels`, `ChatThreadViewModel`, `ChatThreadScreen`)** (`#4`):
  - Replaced per-delta full-timeline SHA-256 recomputation during composition with a thread-safe `TimelineMessageIdCache` in `ChatThreadViewModel` that reuses cached per-item base fingerprints for unchanged `TimelineItem` references while preserving exact `fp:<role>:<sha256_16>:<occ>` deterministic IDs.

## [1.13.0] - 2026-12-23

Feature release giving both user and agent messages full chat-screen width with unmistakable speaker differentiation, plus Material 3 Expressive theme-matched, WCAG-verified syntax highlighting across chat.

### Added
- **Full-Width Chat Layout & Unmistakable User vs. Agent Differentiation (`ChatThreadScreen`, `GroupRoomsStage`, `ChatSettingsSubScreen`)**:
  - Removed narrow capsule, bubble, and column width caps (`84%` / `520dp` user capsules, `332dp` / `620dp` Bubbles-mode agent cards, and `720dp` / `744dp` timeline and composer caps) so both user and agent messages span the full chat width on phones and tablets in both **Standard** and **Bubbles** styles.
  - Redesigned user and pending-outbox prompts as full-width `primaryContainer` / `onPrimaryContainer` tinted cards with asymmetric `6/16/16/6.dp` corners, an RTL-aware `3.5.dp` `primary` start-edge accent rail, a circular **You** speaker badge, inline **Steered** / status / star indicators, unified in-card attachments, and high-contrast structured prompts.
  - Added a fixed-height agent speaker header row to every assistant turn with the active agent's M3E polygon `AgentPolygonBadge`, display name, and optional star indicator, paired with borderless full-width prose (**Standard**) or neutral full-width `surfaceContainer` cards (**Bubbles**).
  - Brought multi-agent Group Rooms (`RoomEventCard`) and the Chat Settings style preview cards into full-width visual parity.
- **Material Expressive Theme-Matched Syntax Highlighting (`HyloSyntaxPalette`, `MarkdownContent`)**:
  - Added `HyloSyntaxPalette` in `:core:designsystem`, deriving harmonic HCT token colors from the active `ColorScheme` (Signature, Dynamic Wallpaper, and all 8 Agent Seeds across Light, Dark, and AMOLED) and solving HCT tones to guarantee WCAG contrast (`>= 5.0:1` for primary code tokens and inline code, `>= 4.8:1` for annotations, `>= 4.5:1` for comments and punctuation).
  - Upgraded chat code blocks to a linear-time, language-aware highlighter supporting Kotlin/Java/JS/TS/C/C++/Rust/Go/Swift/Dart/CSS, Python/Bash/YAML/TOML/Nix/Ruby, SQL, JSON/JSONC, HTML/XML/SVG, and unified diffs, with non-color typographic cues (`SemiBold` keywords, `Medium` types, `Italic` comments) and theme-matched inline code pills.

## [1.12.0] - 2026-12-23

Feature release adding native `manage_connections` approval cards so installing MCP servers, connecting or reconnecting hosted connectors, and enabling/authorizing apps can be reviewed and approved directly in Hylo instead of timing out at `deadline_at`.

### Added
- **Connection Operation Protocol & Engine (`ConnectionOperationModels`, `GatewayEvents`, `GatewaySessionEngine`)**:
  - Added typed decoding for `connection.request` and `connection.update` events, `pending_connection` hydration on `session.resume` / `session.create`, and JSON-RPC responders for `connection.respond`, `connectors.operation.status`, and `connectors.operation.wake` with sibling-profile routing.
  - Tracked open connection operations in `GatewaySessionEngine.pendingConnectionOperations` with monotonic `seq` gating (dropping stale frames and preventing settled operations from resurrecting) and redacted `env` values in `toString()`.
- **Inline Connection Approval Cards (`ConnectionOperationCard`, `ServerRequestDeck`, `ChatThreadViewModel`, `ChatThreadScreen`, `HyloBubbleChatActivity`)**:
  - Added an interactive M3E `ConnectionOperationCard` displaying each target's `kind`, `action`, `state`, description/error details, full MCP `launch.target` (`stdio` command line or `remote` URL), `env` names, `cwd`, and live countdown to `deadline_at`.
  - Rendered ephemeral `required_env` fields (masked `OutlinedSecureTextField` with `WindowManager.LayoutParams.FLAG_SECURE` whenever any field has `secret == true`, wiped on submit/dispose and never saved to drafts), per-target **Approve**/**Try again** and **Skip**, OAuth `connect_url` **Authorize** with automatic `ON_RESUME` wake/refresh, and **Continue**/**Dismiss**.
  - Paused turn stall detection while a connection approval card is waiting for user input.
- **Needs Attention Banner & Tap-to-Open Notifications (`ChatsHubViewModel`, `HyloLiveUpdateManager`)**:
  - Surfaced open connection operations in the Chats Hub **Needs Attention** banner (`CONNECTION` badge).
  - Added private, strictly tap-to-open background alerts for `connection.request` (no notification quick-approve for MCP installs or credentials) that cancel automatically when settled or foregrounded.

## [1.11.1] - 2026-12-23

Bugfix release fixing live synchronization between Android Conversation Bubbles, full-screen chats, and notification quick replies so messages sent from a bubbled chat appear immediately in the full chat.

### Fixed
- **Bubble-to-Full-Chat Message Synchronization (`ChatSessionSyncCoordinator`, `ChatThreadViewModel`, `HyloNotificationActionReceiver`)**:
  - Added a process-wide `@Singleton` `ChatSessionSyncCoordinator` shared across `MainActivity`, `HyloBubbleChatActivity`, and `HyloNotificationActionReceiver` so user messages sent from a bubbled chat (or notification quick reply) immediately appear in the open full chat and vice versa, regardless of whether `prompt.submit` resolves before or after `message.start`.
  - Synced live steers (`session.steer` and `prompt.steer_queued`), queued prompt edits (`prompt.replace_queued`), side-agent commands (`/btw` and `/bg`), and history-mutating actions (`undo`, `rewind`, `regenerate`, `compress`, and checkpoint restore) across sibling `ChatThreadViewModel` instances.
  - Prevented duplicate outbox dispatch on reconnect when both full chat and bubble are open on the same session, and preserved recently admitted unpersisted tail messages across concurrent `session.transcript` reloads.

## [1.11.0] - 2026-12-22

Workflow and navigation release adding the read-only "Ask Hylo" text-selection intent, quick phrases and single-turn instruction cards, message-level favorites with offline saved copies, and a conversation minimap jump rail for long threads.

### Added
- **Android Text-Selection Menu — "Ask Hylo" (`K1`)**:
  - Added a read-only `ACTION_PROCESS_TEXT` `<intent-filter>` on `MainActivity` (`process_text_ask_hylo = "Ask Hylo"`) with zero new permissions, never calling `setResult` and clearing processed extras after handling.
  - Added `StartNewChatSource.PROCESS_TEXT` and surrogate-safe `clampSharedTextUtf8` (16,000 chars and 16,384 UTF-8 bytes) with toast feedback when truncated, flushing the existing draft before populating the new session composer (never auto-sending).
  - Added a horizontal `FilterChip` target-agent picker inside the confirmation dialog when multiple agent profiles exist.
- **Quick Phrases & Single-Turn Instruction Cards (`K2`)**:
  - Added a dedicated `hylo_quick_phrases` DataStore (`QuickPhrasesRepository`, max 30 entries with oldest-unpinned eviction, 2 KB UTF-8 content clamp, 60-character title clamp, and one-time idempotent seeding of 5 editable starter cards).
  - Added `QuickPhrasesSheet` with inline create/edit/pin/delete controls accessible from the `+` attach sheet, send long-press menu, and **Host > Config > App Settings > Chat > Quick phrases**.
  - Added dismissible `ArmedInstructionPill` above the composer so single-turn instruction cards prepend once on send/steer without mutating `SOUL.md` or system prompts, clearing automatically on send, steer, or session switch.
- **Message-Level Favorites & Starred Replies (`K3`)**:
  - Added a dedicated `hylo_message_favorites` DataStore (`MessageFavoritesRepository`, max 200 entries with oldest eviction, 1,000-character ICU-safe excerpt sanitization, 16 KB UTF-8 `fullMarkdown` clamp, and host-removal cleanup via `clearForMachine`).
  - Added deterministic SHA-256 content-fingerprint message IDs (`fp:<role>:<sha256_16>:<occ>`) so stars survive transcript reloads across sessions.
  - Added Star/Unstar actions on both user and assistant messages, **Starred in chat** in the active chat overflow menu, **Starred** entry points in both Classic (`ChatsHubScreen`) and Bot-First (`BotModeChatsContent`) Chats Hubs, and `StarredMessagesSheet` with inline **"View saved copy"** expansion, jump-to-message, open-session, and unstar actions.
- **Conversation Minimap Jump Rail (`K4`)**:
  - Added `ConversationMinimapRail` along the right edge for conversations with 10+ turns, featuring 2-second idle auto-fade, user/assistant tick markers, starred message indicators, a live viewport thumb, and a tabular-numeric (`tnum`) scrub preview pill.
  - Routed minimap jumps through the serialized `ChatJumpRequest` scroll coordinator so scrubbing and starred-message jumps never collide with streaming bottom-pinning.

## [1.10.0] - 2026-12-22

Major feature release delivering persistent drafts and resume-last-chat, stall recovery with queued model switching, native Android Conversations Bubbles, on-device Read Aloud and segmented voice dictation, reusable parameterized routine templates, and Android ICU regex compatibility fixes.

### Added
- **Per-Chat Persistent Drafts & Resume Last Chat (`B1`)**:
  - Persisted composer text and eligible attachment metadata (uploaded `remoteAttachment` items and app-cache captures only; never expired external `content://` URIs) in a dedicated `hylo_chat_drafts` DataStore keyed by `(machineId, profileName, sessionId)` with 300 ms debouncing, immediate flush on pause/stop/session switch, 16 KB UTF-8 cap, and 50-entry LRU eviction.
  - Added opt-in **Resume last chat** under **Host > Config > App Settings > Chat** (default ON) for cold launcher starts without hijacking explicit deep links or `FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY`, plus host-removal cleanup in `StudioDeckViewModel.removeMachine`.
- **Wait-Time Indicator, Stall Recovery & Queued Model/Effort Switch (`B2`)**:
  - Added a live tabular elapsed wait indicator (`Waiting for model… 14s`) from dispatch until first output, pausing/resetting during reasoning streaming, active tools, or pending `server_requests`.
  - Surfaced **Try fallback** (from host `fallback_providers` or `fallbackModel`) and **Switch model** (opening `TwoStepModelEffortSheet` directly on Step 2) after `60s` stalled; explicit stall recovery interrupts and switches immediately.
  - Queued mid-turn model/effort changes client-side while `isRunning == true` (`"Switches to <model> after this reply"`) and dispatched them once on `MessageComplete`, clearing on cancel/dismiss/session close.
- **Native Android Conversations Bubbles (`B3`)**:
  - Added `HyloBubbleChatActivity` (`exported="false"`, `allowEmbedded="true"`, token-validated via `EXTRA_INTERNAL_TOKEN`), `BubbleMetadata` notifications with `FLAG_MUTABLE` explicit intents, dynamic conversation shortcuts, `setAllowBubbles(true)` on chat reply notifications, and isolated foreground tracking so active bubbles never suppress alerts for other chats (zero `SYSTEM_ALERT_WINDOW`).
  - Added opt-in **Enable chat bubbles** toggle and **Android bubble settings** deep link under **Host > Config > App Settings > Notifications**, plus **"Open as bubble"** in the active chat overflow menu on Android 11+ (with clean fallback to `MainActivity` on API 29 or when Bubbles are disabled).
- **On-Device Read Aloud & Segmented Voice Dictation (`B4`)**:
  - Added per-reply **Read Aloud** (Android `TextToSpeech`) with `SpeechMarkdownSanitizer` stripping fenced code blocks, tables, inline URLs, `::blocks{...}`, `MEDIA:` lines, Markdown punctuation, and LaTeX delimiters, plus **VOICE & READ ALOUD** rate (`0.75x`–`1.75x`) and auto-stop-on-dictation settings under **Host > Config > App Settings > Chat**.
  - Added a segmented `SpeechRecognizer` dictation bar (Pause, Resume, Undo, Insert preserving existing draft, Send, Cancel, hold-to-talk slide-up lock across silence pauses, `AudioFocusRequest` pausing, graceful degradation when unavailable) and runtime-only `RECORD_AUDIO` + `<queries>` (`TTS_SERVICE`, `RecognitionService`).
  - Updated `PRIVACY.md` and `docs/play-store/PLAY_STORE_SUBMISSION.md` disclosing optional user-initiated `RECORD_AUDIO`.
- **Save Task as Routine with Variable Templates (`B5`)**:
  - Added **"Save as routine"** to the active chat overflow menu, opening `SaveTaskAsRoutineSheet` with automatic secret scrubbing (`BrowserRecordRedactor` plus `password=`/`token=`/`user:pass@host`) into protected `{{vault:...}}` and `{{ask_user:...}}` tokens, suggested blanks for concrete URLs/dates/paths, and `{{variable:default}}` editing with escaped literal brace support.
  - Added a dedicated `hylo_routine_templates` DataStore (global up to 50 templates, LRU eviction), **Saved Templates** list + `RunRoutineTemplateSheet` (**Edit first** / **Send now**) in **Routines > Cron**, and `pendingCronDraft` handoff prefilling **Schedule Cron** with name, scrubbed prompt, schedule, and target `@profile`.

### Fixed
- **Draft Survival & One UI Bubble Registration**:
  - Prevented cold-start composer empty echoes and ViewModel teardown cancellation from wiping persisted drafts (`B1`).
  - Enabled `setAllowBubbles(true)` on `CHANNEL_CHAT_REPLIES`, attached `BubbleMetadata` / conversation shortcut on API 30+ to break Samsung One UI's hidden-toggle deadlock, and deep-linked directly to `Settings.ACTION_APP_NOTIFICATION_BUBBLE_SETTINGS` (`B3`).
- **Android ICU Regex Compatibility (`SpeechMarkdownSanitizer`, `RoutineTemplateEngine`, `BrowserRecordRedactor`)**:
  - Escaped literal closing braces (`\}`) in regex patterns rejected by Android ART's ICU regex engine (`PatternNative.compileImpl`), fixing crashes when tapping **Read Aloud** and **Save as routine**, and added reflection-based ICU brace-safety regression tests across all three classes.
  - Hardened `HyloLocalTtsController` init callbacks to post to the main handler after engine assignment and report `engine.speak(...)` failures cleanly.

## [1.9.5] - 2026-12-21

Faster perceived startup when creating a new chat session, with instant composer transition, visible in-flight progress feedback, and extra timeout headroom during gateway `fsync` spikes.

### Improved
- **Instant New Chat Composer (`ChatModels`, `ChatThreadViewModel`, `StudioDeckShell`)**:
  - Opening New Chat now transitions immediately into the `"New chat"` composer (`isCreatingSession`) so you can start typing while `session.create` runs in the background.
  - Added `openPendingNewSession`, `attachPendingCreatedSession`, and `cancelPendingNewSession` so typed text and draft attachments are preserved when the server responds, backing out early prevents late navigation hijacks, and RPC failures return cleanly to the roster.
- **In-Flight Creation Feedback (`ChatsHubScreen` & `ChatThreadScreen`)**:
  - Replaced the New Chat FAB icon with `HyloLoadingIndicator` while creation is in flight and ignored repeat taps.
  - Disabled Send and displayed `HyloLoadingIndicator` inside the send pill until the created session ID attaches.
- **Session Create Timeout Headroom (`ChatsHubViewModel`)**:
  - Raised the `session.create` RPC timeout from `15s` to `30s` (`SESSION_CREATE_TIMEOUT_MS`) so host-side `fsync_directory` stalls do not abort new session creation prematurely.

## [1.9.4] - 2026-12-21

Chat UI polish eliminating layout jumping during live tool calls, smoothing motion across chat accordions and streaming prose, and improving contrast on the composer context usage indicator.

### Fixed
- **Collapsed-by-Default Tool Calls with Live Preview (`ChatThreadScreen` & `ChatToolTimeline`)**:
  - Kept `UnifiedTurnProcessRail` tool calls collapsed by default while tools run (`visible = toolsExpanded`) so per-tool expand/collapse transitions no longer make the chat screen jump up and down.
  - Added a single-line live preview of the currently running tool call(s) (`formatRunningToolsPreview`) alongside the tool category icon inside the fixed-height `48.dp` bar, with the `2.5.dp` progress bar overlaid flush along the bottom edge so height stays identical from running through completion.
  - Tapping the collapsed bar now expands all tool calls in the turn (removing the 4-item live truncation) and tapping any row opens `ToolDetailsSheet` immediately.
- **Smoother Chat Motion & Zero Stream-End Reflow**:
  - Updated `StreamingProseRailWrapper` to overlay the fading left streaming rail in the margin instead of shifting prose horizontally and tearing down/reflowing `MarkdownContent` when streaming finishes.
  - Removed competing nested springs on `FoldedTurnActivityRow` and standardized chat disclosures, chevrons, cards, top-bar title crossfades, jump-to-bottom pill, progress bar, and composer Send/Stop & Slash buttons on critically damped smooth transitions (`HyloMotion.effectsDefault` / `effectsFast`).
- **Higher-Contrast Composer Context Indicator (`ComposerContextUsageHairline`)**:
  - Inset the rounded `3.dp` context bar cleanly inside the top of the composer pill so the `24.dp` corners and `1.dp` frosted border no longer clip or wash out its ends.
  - Replaced the pale translucent track and fill with a high-contrast recessed track (`surfaceContainerLowest` in dark/AMOLED themes, `onSurface` 16% in light themes) and full-opacity semantic fill colors (`primary`, amber at ≥70%, `error` at ≥88%) with smooth color transitions.

## [1.9.3] - 2026-12-21

Brand and visual identity refresh adopting the new winged `h` Hermes icon across the Android app, system icons, documentation, and Google Play Store assets.

### Changed
- **Winged `h` App Icon & System Drawables**:
  - Replaced the `H` + sparkle icon with a sculpted winged `h` mark pairing rounded Material 3 Expressive terminals with a 3-feather Hermes wing over a deep indigo backdrop (`ic_launcher_background.xml`, `ic_launcher_foreground.xml`).
  - Updated `ic_launcher_monochrome.xml` (Android 13+ Material You themed icons) and `24dp` status bar / Quick Settings icons (`ic_hylo_notification.xml`, `ic_hylo_qs_tile.xml`) with a clean 2-contour winged `h` silhouette.
- **Documentation & Play Store Branding**:
  - Updated `docs/assets/hylo-logo.svg`, full-bleed `docs/play-store/icon-512x512.png`, and `docs/play-store/feature-graphic-1024x500.png` to match the new winged `h` identity and violet-to-coral palette.

## [1.9.2] - 2026-12-20

Hotfix release fixing chat thread scroll position stability when sending follow-up messages and when opening previous sessions.

### Fixed
- **Follow-Up Message Scroll Stability (`ChatThreadViewModel` & `ChatThreadScreen`)**:
  - Updated `workingState` before removing admitted prompts from Room's `pending_submissions` outbox so `uiState` transitions atomically from outbox to timeline without an intermediate frame where `tailItemKey` reverts to the prior assistant response.
  - Replaced three competing `LazyListState` scroll effects (`afterContentPadding`, `tailItemKey`, and `isRunning`) with a single serialized scroll coordinator so `MutatorMutex` calls never cancel in-flight scrolls mid-turn.
  - Fixed bottom-pinning during streaming and post-`MessageComplete` layout settling (action bar, link previews, GenUI boards) by distinguishing genuine user scroll input (`DragInteraction` + `NestedScrollSource.UserInput`) from programmatic scrolling and guarding `MutatorMutex` interruptions with `currentCoroutineContext().ensureActive()`.
  - Prevented tall latest messages from jumping back to offset `0` by scrolling strictly by pixel overflow when the last item is already visible, and ignoring reverted `tailItemKey` values already seen in the session.
- **Opening & Switching Previous Sessions**:
  - Tracked session scroll epochs cleanly across `activeSessionId` / `storedSessionId` resolution (`SessionEpochTracker` + `key(sessionScrollEpoch)`) so switching sessions resets `LazyListState` cleanly while runtime ID upgrades stay anchored.
  - Snapped newly opened previous sessions instantaneously to the exact bottom of the latest message once `LazyColumn` layout commits, with an initial layout-settle window so header/dock/media sizing never leaves the viewport on an older message.
  - Preserved user scroll position on `Load older` and `Jump to owner`, while re-pinning to the bottom on Send, Steer, Regenerate, and Jump-to-bottom.

## [1.9.1] - 2026-12-20

Hotfix release fixing agent-generated inline media loading across profiles, workspaces, and sandboxes, plus streaming gallery stability and standalone `MEDIA:` Markdown parsing.

### Fixed
- **Agent-Generated Media Loading (`/api/fs/read-data-url`)**:
  - Added `GET /api/fs/read-data-url` support (`GatewayFsDataUrlResponse` + `getGatewayFsDataUrl`) and routed gateway-local image paths (`MEDIA:<path>`, local Markdown images, local `file:///...` URIs, and prompt attachments) through it instead of `/api/media`, which returns `403 Path outside media roots` for files outside `~/.hermes/{images,screenshots,cache}` (such as profile homes, project workspaces, `/tmp`, and sandboxes).
  - Introduced `GatewayMediaScope` / `LocalGatewayMediaScope` (wired from `StudioDeckShell` and `ChatThreadScreen`) to pass the active `machineId`, `profile`, and `session_id` to `/api/fs/read-data-url`, with automatic fallbacks when a session ID is unpersisted or when talking to older gateways via `/api/media`.
  - Preserved strict `SEC-02` origin and SSRF checks across cross-origin `/api/fs/read-data-url`, `/api/media`, `/api/media/proxy`, and remote-host/encoded-traversal `file://` URIs.
- **Streaming Gallery State & Standalone `MEDIA:` Parsing**:
  - Fixed `InlineMediaGalleryCard` resetting already-loaded images back to the `"Generated media"` placeholder when a gallery expands during streaming.
  - Hardened standalone `MEDIA:` line parsing in `MarkdownContent` to handle optional whitespace after `MEDIA:`, matching quotes/backticks, bold/italic wrappers, and underscored paths while keeping inline prose and fenced code blocks literal.

## [1.9.0] - 2026-12-19

Minimalist chat UX upgrade bringing compact tool and subagent timelines, a two-step model and thinking effort picker with favorites, adaptive selectable reasoning, swipeable inline galleries with save-to-device, and smoother Android input and scroll behavior.

### Added
- **Compact Tool Timeline & Tool Details Sheet**:
  - Replaced stacked divider tool blocks with a quiet vertical connector rail (`CompactToolTimeline`) featuring tool-category icons, relative `+0.0s` / `+1.5s` timeline offsets, concise 1-line arg summaries, and tabular durations.
  - Eliminated double-disclosure on finished turns: tapping `FoldedTurnActivityRow` (`OverlappingToolKindIcons` + summary) expands straight into the reasoning block and tool timeline.
  - Added `ToolDetailsSheet` so tapping any tool call opens selectable, copyable full **Input**, **Diff**, and **Output** panels without bloating the chat transcript.
- **Two-Step Model & Thinking Effort Sheet**:
  - Replaced the monolithic model sheet and nested reasoning dialog with `TwoStepModelEffortSheet`: Step 1 opens directly to session context, an inline discrete **Thinking level** slider + direct-tap stop pills, and a single `"Switch model ›"` row; Step 2 slides in-place to a searchable list with DataStore-persisted **Favorites** (`starredModels`) and collapsible provider accordions.
- **Adaptive Selectable Reasoning & Long-Section Reader**:
  - Wrapped reasoning in `SelectionContainer` (`AdaptiveReasoningBody`) without nested scroll traps; long reasoning blocks and routine deliveries route to `LongSectionDetailsSheet` with Markdown rendering and one-tap copy.
- **Swipeable Centered Media Galleries & Save to Device**:
  - Grouped consecutive Markdown images into centered, viewport-fitted swipeable galleries (`InlineMediaGalleryCard`) with a compact thumbnail strip and hairline-separated **Save** (MediaStore `Pictures/Hylo`) and **Share** actions below both inline previews and the swipeable `ChatMediaGalleryLightboxDialog`.
- **In-Place `delegate_task` Subagent Timeline & Live Inspector**:
  - Rendered delegated subagents inline (`InlineSubagentTimeline`) with nested indentation, live `GatewayEvent.SubagentActivity` status, an inline **Stop** (`subagent.interrupt`) button, and `SubagentInspectorSheet` polling `subagent.tail` in place.

### Changed
- **Cleaner Active Chat Top Bar**:
  - Removed the redundant top-bar rename pencil icon (rename remains in the session/model sheet and overflow menu) and replaced it with a circular tonal button displaying the current model provider glyph (`ProviderLogoGlyph`) that opens the Model & Thinking sheet directly.

### Fixed
- **Android Soft Keyboard, Reduced-Motion Jump & Scroll Stability**:
  - Added `Modifier.commitComposingOnEnter` on the composer's `BasicTextField` for reliable Enter key behavior on Samsung Keyboard and SwiftKey.
  - Updated Jump-to-Latest to skip animations when system animations are disabled (`MotionDurationScale == 0f`) or `LocalHyloCalmerMotion` is enabled, and morphs into a tinted `↓ New reply` pill when new output arrives while scrolled up.
  - Added smooth height stabilization (`heightIn` + `animateContentSize`) on `LinkPreviewCard`, `InlineMediaGalleryCard`, and `FoldedTurnActivityRow`.

## [1.8.3] - 2026-12-19

Full hardening and remediation release covering all Critical, High, and Medium findings from the 2026-12-18 code review plus open accessibility and UX items.

### Added
- **`play` / `foss` Distribution Flavors (`SYS-01`)**:
  - Split builds into `play` (Google Play submission, `ENABLE_KEEP_ALIVE_FGS=false`, zero `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_REMOTE_MESSAGING` permissions or keep-alive service/receiver surface) and `foss` (direct open-source distribution retaining the opt-in keep-alive foreground service).
- **Toolchain Upgrade (`SYS-04`)**:
  - Upgraded to AGP `9.1.0`, `compileSdk = 37`, and Hilt `2.59.2` (keeping `targetSdk = 36` and `minSdk = 29`) with AAR metadata checks enabled.

### Security
- **Lockscreen Notification Security (`SEC-01`)**:
  - Required authentication (`setAuthenticationRequired(true)`) on all inline notification actions (`Approve once`, `Deny`, `Clarify Reply`, `Quick Reply`).
  - Set `VISIBILITY_PRIVATE` with sanitized `setPublicVersion(...)` content across all notification builders.
- **Media, SSRF & `FLAG_SECURE` Hardening (`SEC-02`, `SEC-03`, `SEC-04`, `MED-03`, `MED-04`)**:
  - Enforced paired-origin checks and public-address validation across `/api/media/proxy` and external HTTPS branches; respected the chat link-previews preference before auto-proxying remote Markdown images.
  - Switched IPv6 preview validation to a strict Global Unicast (`2000::/3`) allowlist and rejected additional reserved IPv4/IPv6 ranges.
  - Hardened `DraftSkillReviewSheet` with `FLAG_SECURE`, recursive `ContextWrapper` / `DialogWindowProvider` window unwrapping, and in-memory state instead of `rememberSaveable`.
  - Added 15s call timeouts and 15 MiB streaming byte caps to preview/Coil clients, prefix-based data URL parsing, and a shared `isSafeExternalContentUri` helper.
- **Redaction & Credential Vault (`MED-01`, `MED-02`)**:
  - Hardened `BrowserRecordRedactor` (`autocomplete` whitespace tokenization, broader secret patterns, URL query redaction, placeholder validation).
  - Added atomic `updateCredentials` mutations inside `KeystoreCredentialVault.mutateLocked`.

### Changed
- **Network, Protocol & Event Isolation (`NET-01..04`, `MED-05..07`, `Hylo-A1`)**:
  - Preserved all multi-question `ClarifyResult.answers` pairs in `respondCanonicalControlPrompt`.
  - Decoupled high-rate streaming delta events from control/ephemeral events (`controlEvents`), migrated control-only ViewModels (`ChatsHubViewModel`, `RoutinesViewModel`, `AgentsStudioViewModel`) to `controlEvents`, and coalesced `SessionReloadSignal`s.
  - Atomically fenced `GatewaySessionEngine` sockets and `BrowserStreamClient` listeners with monotonic epochs, immediate in-flight RPC failure on disconnect, and an 8 MiB binary frame cap.
- **Design System & GenUI Hardening (`GEN-01..04`, `MED-08..10`)**:
  - Enforced expanded block budgets, parser caps, and finite slider bounds in GenUI; added trailing-flush pacing in `HyloFrostedGlass` and `Path`/projection reuse plus overflow guards in `GenUiChartCanvas`.
  - Replaced nested intrinsic measurements in `HyloLatexMath` with single-pass custom `Layout`s and bounded input/AST/matrix sizes.
- **R8, Open-Source Notices & Docs (`MED-18`)**:
  - Narrowed `app/proguard-rules.pro` with `-keepattributes Signature` and `@Serializable`-scoped rules; added full BSD-2-Clause, MIT, and Apache-2.0 texts to `THIRD_PARTY_NOTICES.md` and `AboutHyloSubScreen`; synced `PRIVACY.md`, `README.md`, `docs/ROADMAP.md`, and `docs/play-store/PLAY_STORE_SUBMISSION.md`.
- **Accessibility & UX Refinements (`A1`, `A4`, `A5`, `A6`, `C1`, `C2`, `C3`, `E1`, `E4`)**:
  - Added Bot Mode `CustomAccessibilityAction`s, `contentDescription`s across all 4 Home Widgets, 48dp breadcrumb and GenUI link targets, `liveRegion` on status banners, `Role.Tab` selection semantics, un-nested Group Rooms `@handle` field, unified avatar colors, flat `EnvSecretsSubPane`/skill-hub lists, separated session Rename action, unified `SessionModelPickerSheet` scrolling, and `rememberSaveable` sheet/dialog state.

### Fixed
- **State Machine, Cold-Start, Workspace & Live Browser Fixes (`APP-01..06`, `HOST-01`, `SYS-02..03`, `MED-11..17`)**:
  - Fixed `pruneEmptySessions` targeting, cross-session/host coroutine cancellation and `coordinateEpoch` gating across all 4 main ViewModels, Onboarding back-dismissal cleanup, rowId-range deduplication, and `uniqueItemKey` routing including synthesized `MessageStart` keys (`APP-04`).
  - Fixed remote unpin handling, machine-removal DataStore/widget cleanup, `onSuccess`-only Git commit and Kanban draft clearing, streaming 64 KB workspace uploads, and the 256 KB read-only cap in `FileEditorSheet`.
  - Fixed cold-start notification action `session.resume` hydration, `HyloBackgroundSyncWorker` lifecycle cleanup, `PhaseFiveActionRouter` cold-start queuing, keep-alive stop race guarding, widget heights, streaming Markdown memoization, `LiveBrowserSheet` back/retry/viewport/scroll handling, temp file cleanup, bitmap recycling, and `RAW_YAML` reload/dirty-state guards.
- **Test Stability**:
  - Stabilized `Wave4HostControlPlaneTest` async completion checks to wait on ViewModel state signals instead of MockWebServer receipt flags alone.

## [1.8.2] - 2026-12-18

### Fixed
- **False Queued / Steering Prompts When Idle**:
  - Fixed a race condition in `ChatThreadViewModel.dispatchOutboxEntity` where a `prompt.submit` response returning `status = "queued"` after `message.start` had already fired misclassified the active turn as a queued admission and displayed `"Queued (1)"` / `"Steer now"`.
  - Stopped `session.info` from pinning `isRunning = true` when `queue_held == true`, cleared single-entry `optimisticTurnAdmissionIds` when `message.start` arrives without `admission_id`, and cleared blank-text (image-only) pending admissions cleanly when `message.start` omits `admission_id` and `display_text`.
  - Kept `isRunning = false` when queueing while idle, and reconciled `pendingAdmissions` through `filterDisplayableQueuedAdmissions` on `message.complete` so stale queued entries are removed when a turn finishes.
  - Gated `QueuedAdmissionsStrip` in `ChatThreadScreen` on `queueHeld == true || (isRunning && pendingAdmissions.isNotEmpty())` and hid `"Queue prompt"` and `"Steer mid-turn"` in the composer long-press menu when no agent turn is active.
  - Added regression tests in `ChatThreadViewModelTest` and `ChatThreadRedesignTest`.

## [1.8.1] - 2026-12-18

### Changed
- **Package & Application ID Migration (`app.pixelmark.hylo`)**:
  - Migrated Android `applicationId`, all Gradle module `namespace`s, Kotlin source/test packages (`:app` and all `:core:*` modules), Room schema directory (`app.pixelmark.hylo.core.database.HyloDatabase`), ProGuard serialization rules, PKCE callback intent URI, and Play Store metadata/documentation from `us.snakepit.hylo` to `app.pixelmark.hylo`.

## [1.8.0] - 2026-12-18

### Added
- **Minimalist Editorial Chat Redesign**:
  - Replaced stacked top bars with a single bot-first chat header highlighting the active teammate, provider brand mark badge (`ProviderBrandMark`), and quick access to the unified Session & Model / Context sheet (including `×N` compaction count pill).
  - Replaced card-wrapped assistant replies with wider edge-to-edge editorial prose, added structured prompt card parsing (`StructuredPromptParser`), unified reasoning + tool progress into a single live process rail, and added a minimalist hairline context-usage bar along the top of the composer dock.
- **Readmorph-Inspired Markdown Typography & Reading Settings**:
  - Added `LocalChatReadingTypography` and `resolveReadingMetrics` in `MarkdownContent` for proportional `H1`–`H4` heading scale, asymmetric vertical rhythm, calm inline code/link colors, per-card code block line-wrap toggles (`CHAT_CODE_WRAP_PREFIX`), and GFM table TSV `Copy` actions (`formatGfmTableForClipboard`), alternating row striping, and right-edge scroll fade cues.
  - Added DataStore-persisted **Reading & Typography** preferences (`ReadingFontFamily`, text scale 85%–135%, `ReadingLineSpacing`, `ReadingParagraphSpacing`, code scale, default code wrapping, WCAG wide prose spacing) and a **READING & TYPOGRAPHY** live Markdown preview section with `Reset` in `ChatSettingsSubScreen`.
- **Play Store Readiness, Privacy Policy & About Screen**:
  - Added [`PRIVACY.md`](PRIVACY.md), **Host > Config > Settings > About Hylo** (`AboutHyloSubScreen` with version info, Privacy Policy, Source Code & Support links, and in-app Open-Source Licenses & Font Notices sheet), and a **Privacy Policy** link on `OnboardingScreen`.
  - Generated Play Store listing assets ([`docs/play-store/icon-512x512.png`](docs/play-store/icon-512x512.png), [`docs/play-store/feature-graphic-1024x500.png`](docs/play-store/feature-graphic-1024x500.png)) and submission checklist ([`docs/play-store/PLAY_STORE_SUBMISSION.md`](docs/play-store/PLAY_STORE_SUBMISSION.md)).

### Changed
- **Battery & Foreground Service Policy Alignment**:
  - Removed the restricted `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` manifest permission and intent; battery optimization links now open Android App Info (`ACTION_APPLICATION_DETAILS_SETTINGS`) or system unrestricted battery settings directly.
  - Migrated `HyloTeammateKeepAliveService` to `FOREGROUND_SERVICE_REMOTE_MESSAGING` and implemented Android 15/16 `onTimeout` cleanup.

## [1.7.0] - 2026-12-17

### Added
- **Show-Once Browser Workflow Capture ("Teach Routine", Phase 3B, `browser_record_v1`)**:
  - Added semantic step capture protocol DTOs (`BrowserStreamRecordCommand`, `BrowserStreamRecordStateEvent`, `BrowserStreamRecordStepEvent`, `BrowserRecordedStep`, `BrowserSessionCreateRequest`, `BrowserRecordingSynthesizeRequest`, `BrowserRecordingSynthesizeResponse`) and client-side fail-closed secret/PII scrubbing (`BrowserRecordRedactor`) replacing passwords, OTP codes, payment fields, and raw secret patterns with `{{vault:<host>}}` and `{{ask_user:<field>}}` placeholders.
  - Added live recording controls inside `FLAG_SECURE` `LiveBrowserSheet` (`Record` switch pill, active/paused recording banner with step & scrubbed counters, `Pause`/`Resume` toggle, and `Stop & Draft Skill` handoff) backed by `BrowserStreamClient` recording state management and instant wipe on close.
  - Added **Teach Routine** entry point in `CronRoutinesPane`, `TeachRoutineLauncherSheet` (launch a new browser session with starting URL/goal or attach to an open session), and `FLAG_SECURE` `DraftSkillReviewSheet` (preserving unsaved edits across rotation via `rememberSaveable`, collapsible steps/schedule sections, explicit **Save Skill** / **Save & Schedule Routine** confirmation, and local scrubbed draft fallback when the gateway synthesis endpoint returns HTTP `400`/`404`/`405`/`501`).
- **Standalone `hylo-browser` Hermes Plugin Fallback & Specification**:
  - Added transparent `/api/plugins/hylo-browser/*` REST & ticket-authenticated WebSocket fallback on HTTP `404`/`405`/`501` in `HermesGatewayWave4HostRestExtensions` and `BrowserStreamClient` using `?target_profile=` and JSON body `profile` (avoiding Hermes's `?profile=` plugin route interception) alongside [`docs/specs/hylo-browser-plugin-spec.md`](docs/specs/hylo-browser-plugin-spec.md).

### Changed
- **Home Screen Widgets**: Applied system widget corner radii on API 31+, removed clipped outer stroke borders, and balanced the Teammates widget grid height with a `4x2` default size.

### Fixed
- **Stock Hermes v1.0.6 Compatibility (`session.list`)**: Added legacy `session.list` fallback (`#1` by `@Ichiro786`, plus follow-up guards for `-32602`/`4000`, skipping redundant `scope="live"` / paginated `cursor` retries, client-side search `query` filtering, and `ChatsHubLegacySessionListTest`).
- **Test Stability**: Resolved `GenUiBoardHost` height-settlement race in `Phase5PinnedBoardsUiTest`.

## [1.6.0] - 2026-12-17

### Added
- **Pinned Living Boards (Phase 5.1)**:
  - Added `"Pin to Teammate"`, `"Pin to Today"`, `"Unpin"`, `"Refresh"`, and `"Copy"` actions in `GenUiBoardHost`'s overflow menu with pinned status chips, optional shape customization, and synthetic `GenUiLivingBoardRegistry` scopes (`pinned::profile::<name>`, `pinned::today`) isolated from in-transcript `DuplicatePointer` ownership.
  - Added `PinnedBoardsManager` persisting teammate pins to Room (`AgentProfileEntity.pinnedBoardId`), Today board pins and compact `LivingBriefWidgetSnapshot` JSON to DataStore (`HyloPreferencesRepository`), and best-effort `PUT /api/profiles/{name}/pinned-board` sync with graceful `404`/`405`/`501`/`-32601` fallback for stock Hermes Gateways.
  - Mounted an expandable single-surface **Living Board** drawer inside `ActiveAgentHeroCard` (`Agents`) and a compact **Today** pill/icon button and bottom sheet in `ChatsHubScreen` (both Classic Mode and Bot Mode), with automatic in-place refresh on `cron.changed` and `sessions.changed` events and auto-dismissing 48dp `"Open"` discovery snackbars.
- **Android 16 Presence, Signed Deep Links & Tier 5A Background Reliability (Phase 5.2)**:
  - Added `LiveTurnStage.BROWSER_HANDOFF` with handoff-state preservation across live updates and signed tap-to-open `ACTION_OPEN_BROWSER_HANDOFF` alerts (zero one-tap notification actions) opening straight into `LiveBrowserSheet`, plus signed `ACTION_OPEN_TEAMMATE` and `ACTION_OPEN_BOARD` deep links verified via constant-time `EXTRA_INTERNAL_TOKEN` checks.
  - Added WorkManager (`2.10.1`) periodic background sync (`HyloBackgroundSyncWorker` / `HyloBackgroundSyncScheduler`, 15-minute minimum interval, network-connected constraint) refreshing inbox unread counts (preserving cached badges while offline) and cached pinned Living Brief snapshots.
  - Added opt-in **Keep teammate alerts live** foreground service (`HyloTeammateKeepAliveService`, `foregroundServiceType="dataSync"`) and **Periodic widget & inbox sync** toggles in **Host > Config > Settings > Android 16 System > BACKGROUND RELIABILITY** with immediate start/stop reconciliation and failure rollback.
- **48dp Material 3 Expressive Home Screen Widgets (Phase 5.3)**:
  - Added **Teammates Quick-DM** (`HyloTeammatesWidgetProvider`) rendering up to 4 pinned/active teammates in a symmetric 2x2 grid with live running dots, unread badges, and signed `ACTION_OPEN_TEAMMATE` tap targets (`>= 48dp`).
  - Added **Living Brief** (`HyloLivingBriefWidgetProvider`) rendering up to 3 cached KPI metric pills and up to 3 checklist/summary lines from `LivingBriefWidgetSnapshot` with adaptive height line capping, fallback teammate-board routing (`isTodayBoard`), and signed `ACTION_OPEN_BOARD` tap-through (`>= 48dp`).
  - Added WCAG-verified Light/Dark/Material You widget color tokens and pin actions for both new widgets in **Android 16 System > HOME SCREEN**.

## [1.5.0] - 2026-12-17

### Added
- **Nous Portal Login & Hermes Cloud Agents**:
  - Added RFC 8628 device-code OAuth against `portal.nousresearch.com` (`client_id="hermes-cli"`, `scope="inference:invoke cloud_agents:manage"`) in Onboarding (`NousPortalCard`) and Manage Hosts (`Nous Portal & Cloud Agents`), hardware-backed `CredentialVault` storage, singleflight rotating refresh (`x-nous-refresh-token` header and `refresh_token` form field) preserving credentials on edge/WAF/server transients, multi-team org selection (`409 org_selection_required`), Hermes Cloud agent discovery/wake (`POST /api/agents/{id}/start`), RFC 8693 machine pass token exchange (`AuthKind.NOUS_CLOUD_PASS`) with transparent pass renewal on gateway `401`/`4401`, and graceful browser-PKCE fallback on `unauthorized_client`.
  - Added gateway-hosted Nous Portal subscription controls in **Agents > Models** (`/api/providers/oauth*`), live quota plan/renewal display, confirmation-gated disconnect, and **Subscription** badges on `NOUS` models in chat and routing model pickers.
- **Deterministic Guardrails & `agent.ping` (Phase 4)**:
  - Added `ApprovalRulesModels` (`approval_rules_v1`) and REST integration for `/api/profiles/{profile}/approval-rules*`, `ApprovalRulesSheet` in **Agents** (protected Tier-0 floor banner, rule toggles/deletion, natural-language rule compiler preview/save, and dry-run simulator), `Always` scope preview on `ApprovalCard`, and non-blocking `agent.ping` pills.
- **Specific Routine Notifications & Separated Chat vs. Routine Controls**:
  - Added per-routine/per-run notification formatting with routine names, profile attribution, preview text, grouped IDs, signed direct deep-links, and non-run `cron.changed` suppression.
  - Added **Host > Config > Settings > Notifications** (`NotificationSettingsSubScreen`) separating live active-chat reply/approval alerts from routine updates/approvals and per-routine opt-in notification toggles.
- **Bot Mode Header & Interactive Mode Guide**:
  - Added mode-aware header controls in `StudioDeckShell` and a `?` help action opening `ChatModeGuideSheet` explaining Classic Mode teammate chips and Bot Mode grouped bot trees.

### Changed
- **Models Studio Polish**: Refined the **Nous Portal** card with a compact header, stacked email/host subtitle, labeled token footer with confirmation-gated disconnect, deduplicated single-ring quota totals, and stacked provider/model lines on **Default Profile Model**.

### Fixed
- **Security & Stability Hardening**:
  - Added reference-counted `WindowSecureGuard` (`FLAG_SECURE` overlap protection), `full_backup_content.xml` backup exclusion rules, hardened `LoopbackPkceServer` concurrency and cancellation handling, `HyloLatexMath` parser recursion depth guard (`MAX_LATEX_DEPTH = 24`), `HyloFrostedGlass` frame-paced backdrop invalidation, GenUI parser/chart/state hardening, `GatewaySessionEngine` & `HardenedCoilImageLoader` resilience, and scoped AAR metadata task configuration.

## [1.4.0] - 2026-12-16

### Added
- **Bot Mode & Classic Mode (`AppExperienceMode`)**:
  - Upgraded Room schema to v5 (`MIGRATION_4_5` adding `isPinnedInBotMode` and `isHiddenInBotMode` on `AgentProfileEntity` plus `cwd`, `workspace`, and `projectName` on `SessionSummaryEntity`).
  - Added **Bot Mode** (`BotModeChatsContent`) alongside **Classic Mode** (default), selectable from **Host > Config > Settings**: tree view grouped by bot profile showing recent sessions, collapse/expand toggles, pin and hide controls, a hidden-bots sheet, single-bot drilldown for all sessions, and a long-press action sheet (**New session**, **All sessions**, **View routines**, **Pin**, **Hide**).
- **Chat Settings & Per-Chat Display Controls**:
  - Added `ChatSettingsSubScreen` under **Host > Config > Settings > Chat** featuring **Standard** vs **Bubbles** preview cards, **Dismiss keyboard after sending**, **Workspace location** header subtitle toggle (`~` path collapse vs. project name), **Stream replies** buffering toggle (`"Writing reply..."` pill until complete when off), **In New Chats** defaults (**Tool calls**, **Thinking**, **Fold finished turns**, **Link previews**, **Memory updates**), **Open links in Hylo** (Chrome Custom Tabs via `ChatUrlOpener` with default browser fallback), and Group Room **Activity emoji** (`resolveRoomActivityEmoji`).
  - Added a per-chat **Chat display** sheet in active chats' top-right avatar overflow menu with **Reset to defaults** and 200-entry capped DataStore persistence (`ChatDisplayOverrides`).

### Changed
- **At-a-Glance Active Agent Visibility**:
  - Added an active agent subtitle indicator in top bars (`StudioDeckShell`), pinned the active teammate chip first in the Chats Hub `TEAMMATES` strip, and replaced the generic empty-state Chats Hub emblem with the active agent's emblem and host context.
- **Host Control Plane Polish**:
  - Hid dotfiles by default in **Host > Workspace > Files** with a `Show hidden` toggle; upgraded **Host > Runtime > Memory** with `All | Memory | Skills` filters, formatted usage counts, and an inline live Curator output panel; improved **Host > Config** acronym formatting (`LSP`, `MoA`) and recategorized `Other` entries; refined **Host > Ops** analytics with formatted counts, singular/plural fixes, expandable `Top Tools`, active host details, and a confirmation dialog before switching update channels.

## [1.3.0] - 2026-12-16

### Added
- **Persistent Teammate Threads (Phase 1)**:
  - Upgraded Room schema to v4 (`MIGRATION_3_4`) to persist canonical bot-chat session metadata (`AgentProfileEntity` & `AgentProfileDao`), added a `TEAMMATES` strip in `ChatsHubScreen`, quick DM triggers in `AgentSwitcherSheet`, `CanonicalTeammateCoordinator`, and a `RoutineDeliveriesHeaderStrip` in `ChatThreadScreen`.
- **Live Browser Peek & "Take Control" Handoff (Phase 2)**:
  - Added support for `browser.handoff` requests, `BrowserStreamClient`, `BrowserCoordinateMapper`, a `FLAG_SECURE`-hardened interactive `LiveBrowserSheet` modal, and live browser session controls in **Host > Runtime > Browsers**.
- **Event-Driven Triggers & Unified Routines (Phase 3A)**:
  - Added REST & WebSocket integration for `/api/triggers/*` and `triggers.changed` events alongside cron routines, including an event trigger editor (`EventTriggersSheet`), dry-run filter testing, delivery history logs, and `FLAG_SECURE` signing-secret reveal/rotation.

### Changed
- **Chats Hub Navigation**: Simplified Chats Hub chrome to a single primary FAB and shortened the cleanup action to `Clean (N)`.
- **Agents Studio Polish**:
  - Renamed the capabilities tab to `Tools` and upgraded its sub-tabs (`Skills`, `Toolsets`, `Plugins`, `MCP`) to compact Material 3 `FilterChip`s.
  - Added real-time local `Installed Skills` filtering alongside remote Skills Hub search with `All | Enabled | Locked` chips, a single-line `New skill` action row, deduplicated skill subtitles, and tap-to-edit `SKILL.md` split rows.
  - Updated **Models** routing studio with collapsible `Auxiliary Task Models` (normalized Title Case titles and `Auto (inherits default)` targets), `ctx 1M` context labels, configured MoA reference model pills, structured Fallback rows, semantic Credential Pool health pills (`dead`, `exhausted`, `ready`), and eliminated duplicate active hero profiles on the **Agents** tab.
- **Routines & Kanban UX Polish**:
  - Updated **Routines** with a single-line search pill, `Active | Paused | Errors` status filter chips, unbroken `FlowRow` run timestamps, grouped **Channels** + **Teammate Chat** delivery targets (deduplicating `Inbox`), friendly schedule presets, single-row capitalized Blueprints category chips, and a centered Inbox empty state.
  - Separated the Kanban board switcher from a pinned `+ Task | Dispatch | + Board` action bar, added a scrollable column-jump chip strip with automatic scroll to the first non-empty column, expanded priority presets to `0–100` (`Normal`, `Medium`, `High`, `Urgent`), and redesigned Kanban Task Detail to open in a selectable Markdown **Read View** for body and comments with an `Edit` mode toggle.

### Fixed
- **Resilient Kanban JSON Decoding**:
  - Enabled `coerceInputValues = true` in `HyloJson`, added `FlexibleJsonSerializers`, and hardened all Kanban response models (`Wave4RoutinesModels`) against float/ISO epochs, explicit nulls, SQLite booleans/JSON strings, and map-shaped columns/links.
  - Added safe structural-only field path diagnostics for `MalformedResponse` errors in `HermesGatewayRestClient` without leaking response bodies or credentials, cleared stale Kanban columns on board switches, and kept custom `KSerializer` implementations in `app/proguard-rules.pro` for R8 release builds.

## [1.2.3] - 2026-12-16

### Fixed
- **Notification Rate-Limiting & Alert Cooldowns**:
  - Added 500 ms per-ID leading+trailing burst throttling and duplicate-snapshot deduplication to `HyloLiveUpdateManager` so parallel tool/subagent bursts coalesce cleanly without triggering Android notification rate violations, and canceled pending trailing flushes immediately when turns complete.
  - Suppressed `CronChanged` and `BackgroundComplete` alerts while Hylo is in the foreground, added a 2-second cooldown on `CronChanged`, and enabled `setOnlyAlertOnce(true)` across approval, background reply, and cron/background notifications to prevent Android alert cooldown violations.
- **UI Polish & Warning Cleanups**:
  - Added explicit `contentColor` to the reasoning-effort `Dialog` surface in `ChatThreadScreen` for consistent dark-mode contrast.
  - Cleaned up remaining Kotlin compiler warnings in `AgentsStudioViewModel`, `ChatThreadScreen`, `StudioDeckShell`, and `WorkspaceFilesGitPane` (migrating `Icons.Rounded.Undo` to `Icons.AutoMirrored.Rounded.Undo`).

## [1.2.2] - 2026-12-15

### Fixed
- **Canonical Approval & Clarify Prompt Support**:
  - Added decoding and projection for canonical Hermes Gateway WebSocket events (`approval.request`, `approval.settled`, `clarify.request`, `clarify.settled`) and `session.resume` / `session.create` snapshot `prompts` arrays (including `edit` approval proposals and choice filtering/ordering).
  - Updated `GatewaySessionEngine` to route responses for canonical prompts through JSON-RPC `approval.respond` (`{session_id, execution_generation, prompt_id, choice}`) and `clarify.respond` (`{session_id, execution_generation, prompt_id, answer}`) requests (with sibling-profile routing and automatic snapshot-reload recovery on rejection) while preserving JSON-RPC response handling for `ServerRequestFrame` prompts (`access`, `network`, batch `clarify`, `sudo`, `secret`, `vault.*`).
  - Restores inline approval cards in chats, Chats Hub "Needs Attention" triage banners, and Android notification quick-actions for canonical gateway turns.
  - Added explicit `contentColor` on `ApprovalCard` and `ClarifyCard` surfaces for consistent dark-mode contrast.

## [1.2.1] - 2026-12-15

### Fixed
- **Dark-Mode & AMOLED Text/Icon Contrast**:
  - Provided `LocalContentColor` from `colorScheme.onSurface` at the root of `HyloExpressiveTheme` and replaced the compact shell's bare root `Box` in `StudioDeckShell` with a themed `Surface`, eliminating black text and icons on dark surfaces across compact layouts.
  - Added explicit `contentColor`, icon `tint`, and `ToggleButtonDefaults.colors(...)` across `HyloExpressiveContainers`, `AppearanceSheet`, **Host** menus and submenus (`HostControlScreen`, `ConfigAndEnvPane`, `WorkspaceFilesGitPane`, `RuntimeAndMemoryPane`, `OpsAndAnalyticsPane`), **Agents** menus (`AgentsStudioScreen`, `GroupRoomsStage`, `ModelRoutingStudioPane`, `CapabilitiesStudioPane`), and **Routines** (`RoutinesHubScreen`, `CronRoutinesPane`).

### Changed
- **Routines Menu Cleanup**: Removed the redundant top-bar refresh button from the Routines screen so the segmented view selector spans the full width.

### Added
- **Battery Optimization Exemption Guidance**:
  - Added a strong recommendation card during onboarding (`BatteryOptimizationRecommendationCard`) and a live status/action entry in **Host > Config > Settings > APP SETTINGS** (searchable) and **Android 16 System > BACKGROUND RELIABILITY** encouraging users to disable Android battery optimization so WebSocket connections, approval alerts, and background/cron notifications stay reliable.
  - Declared `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` and added `HyloLiveUpdateManager` helpers (`isIgnoringBatteryOptimizations`, `buildBatteryOptimizationSettingsIntent`, `openBatteryOptimizationSettings`) with `ON_RESUME` status refresh and safe fallback to Android battery optimization / app details settings.

## [1.2.0] - 2026-12-15

### Added
- **Attention-First Chats Hub & Session Hygiene**:
  - Added a **"Needs Attention"** tonal banner (`CHATS_ATTENTION_STRIP`) above Pinned threads whenever any session across any profile has an open `approval`, `clarify`, `sudo`, `secret`, or `vault.*` prompt, jumping straight into that thread on tap.
  - Upgraded Chats Hub search to query `GET /api/sessions/search` (debounced FTS5 content & session-ID matches with inline match snippets) with automatic offline Room fallback.
  - Added a **"Clean up N empty"** hygiene sweep (`GET/DELETE /api/sessions/empty`) and multi-select batch **Archive** / **Delete** (`POST /api/sessions/bulk-delete` with per-session RPC fallback on legacy gateways).
- **Actionable System Notifications & Cron Alerts**:
  - Low-risk command `Approval` notifications now expose **`Approve once`** and **`Deny`** actions handled via `HyloNotificationActionReceiver` and authenticated with `EXTRA_INTERNAL_TOKEN`; high-risk approvals, `Always`, `Sudo`, `Secret`, and `Vault*` prompts remain strictly tap-to-open.
  - Single-question non-multi-select `Clarify` notifications and background reply completion notifications now support Android **`RemoteInput`** inline replies.
  - Added the toggleable **Cron & Background Results** channel (`CHANNEL_CRON_BACKGROUND`) and **Cron & background alerts** toggle in **Host > Config > App Settings** for `cron.changed`, `background.complete`, and backgrounded `message.complete` alerts.
- **Full Attachments & Authenticated Remote Media**:
  - Tapping the composer attach button now opens an M3E `HyloBottomSheet` with **Take photo** (`TakePicture` via `FileProvider` confined to `cacheDir/camera_captures/`), **Photo library** (`PickMultipleVisualMedia`), and **Files & PDFs** (`OpenMultipleDocuments` up to 16 MiB via `POST /api/chat/file-upload` + `file.attach` + `@file:` prefix).
  - Added `Modifier.contentReceiver` clipboard image paste support on the composer input and document/PDF pills with formatted byte sizes.
  - Added an authenticated gateway `/api/media` & `/api/media/proxy` image loader (`AuthenticatedGatewayMediaLoader`, completely separate from `LocalLinkPreviewImageLoader` / `PublicOnlyDns`) rendering inline Markdown images, standalone `MEDIA:<path>` lines, and prompt image thumbnails with a pinch-zoom lightbox and Android Share action.

## [1.1.0] - 2026-12-15

### Added
- **Centered Session Context Menu (`HyloCenteredSegmentedMenu`)**: Long-pressing a session in the Chats Hub now opens a centered Material 3 Expressive dialog menu with the session title and profile metadata for easier one-handed reach, while keeping background spotlight dimming.
- **Share Sheet Confirmation**: External Android Share Sheet intents (`ACTION_SEND` / `ACTION_SEND_MULTIPLE`) now confirm before creating a new chat session and attaching shared text or images.
- **Android 12+ Data Extraction Rules**: Added explicit `data_extraction_rules.xml` backup/transfer exclusions alongside `allowBackup="false"`.

### Security & Reliability
- **Link Preview SSRF Hardening**: Added `PublicOnlyDns` and a dedicated hardened Coil `ImageLoader` for chat link previews to block loopback, RFC1918, CGNAT, link-local, ULA, and IPv4-mapped IPv6 targets across HTML and image fetches.
- **Internal Intent Authentication**: Signed internal deep links from notifications, Quick Settings tiles, and home widgets with an app-private random token (`EXTRA_INTERNAL_TOKEN`).
- **Vault, WebSocket & Chat Thread Hardening**: Hardened `KeystoreCredentialVault`, `LoopbackPkceServer`, `GatewaySessionEngine`, `TokenRefreshCoordinator`, `ChatThreadViewModel`, and `MarkdownContent`, and migrated image orientation parsing to `androidx.exifinterface:1.4.1`.
- **Release Optimization**: Enabled R8 minification and resource shrinking (`isMinifyEnabled = true`, `isShrinkResources = true`) for release builds.

## [1.0.0] - 2026-12-15

Initial public release targeting Android 10+ (API 29, target SDK 36 / Android 16) and built with Jetpack Compose Material 3 Expressive (`1.5.0`) for the canonical **Hermes Gateway Webapp**.

### Added
- **Foundation, Material 3 Expressive Design System & Gateway Auth**
  - Multi-module Android architecture (`:core:protocol`, `:core:designsystem`, `:core:security`, `:core:database`, `:core:network`, `:core:genui`, `:app`).
  - `HyloExpressiveTheme` with Dynamic Color, Hylo Signature HCT, Per-Agent HCT seed palettes, Light/Dark + AMOLED Pure-Black modes, `Google Sans Flex` + `JetBrains Mono` variable typography, physics-based `MotionScheme`, and a Calmer Motion accessibility toggle.
  - Strictly quarantined `@ExperimentalMaterial3ExpressiveApi` wrappers and M3E Essentials-style segmented settings containers.
  - Android Keystore AES-GCM credential vault, RFC 8252 loopback PKCE broker, Deployment Session Token onboarding, singleflight token refresh, fail-closed cleartext IP policy (HTTPS always; HTTP restricted to explicit opt-in on loopback, RFC1918, IPv6 ULA, and Tailscale CGNAT `100.64.0.0/10`), and `/api/ws` subprotocol ticket WebSocket engine.
- **Expressive Chat, Turn Authority & Inline GenUI**
  - Session hub with stored/live merge, search, pinned threads, Cron and Other Profiles pill filters, swipe actions, and dual M3E FABs.
  - Streaming Markdown timeline with syntax-highlighted code blocks, inline & display LaTeX math, HTTPS link preview strip (toggleable in Settings), collapsible thinking traces, grouped tool pills with `LinearWavyProgressIndicator`, and automatic session title generation.
  - Native Compose GenUI engine (`:core:genui`) with 39-block tolerant AST, interactive Canvas charts, formula/simulation evaluator, Living Board persistence, and Full-Screen Expand view.
  - Floating M3E composer dock with `SplitButtonLayout` modes (Send, Steer, Queue, Background, `/btw`), per-chat model & centered thinking-level switcher, image attachments, slash command autocomplete, crash-durable Room submission outbox, history rewind/edit/checkpoint rollback, and `server_requests` cards (`ApprovalCard` with 2-step arming guard, `ClarifyCard`, and `FLAG_SECURE` Secret/Vault sheets).
- **Multi-Agent Studio, Group Rooms & Capabilities**
  - Agent profiles CRUD, `SOUL.md` editor, per-agent default model, custom `MaterialShapes` polygon avatar & HCT hue picker, export/import, and Bot Chat launch.
  - Multi-bot Group Rooms (`groups.*`), provider-aware Models & Routing studio (MoA/fallback/auxiliary/credential pools + account usage quota rings), Skills Hub carousel, Toolsets, Plugins, and MCP Server + OAuth manager.
- **Routines, Kanban, Workspace & Host Control Plane**
  - Cron Routines CRUD, pause/resume/trigger, Automation Blueprints gallery, Cron Runs inbox, and Kanban board (`kanban.*`) with status transitions and comments.
  - Host Control Plane (`Workspace | Runtime | Config | Ops`) featuring remote workspace file browser/editor/upload, Git stage/diff/commit/push/PR/worktree tools, Subagent & Background Process controls, Memory & Learning Graph viewer, searchable menu-organized Schema Config + `.env` Secrets + **APP SETTINGS** section, Usage Analytics, Live Logs, Doctor/Audit/Update runner, and Android 16 System sub-screen.
- **Android 16 System Integration & Branding**
  - Android 16 `ProgressStyle` Live Updates for active turns and subagents plus high-priority background approval/clarify alerts.
  - Quick Settings tile (`TileService`), system Share Sheet target (`ACTION_SEND` / `ACTION_SEND_MULTIPLE`), M3E Home Screen widgets (Quick Launcher & Recent Chats), and custom H-Spark launcher emblem.
