# Hylo: Product Vision, Material 3 Expressive Guidelines & 5-Wave Roadmap

*Updated: 2026-12-14*
*Status: Wave 1 Spec & Implementation Plan Approved*

Hylo (`app.pixelmark.hylo`) is a ground-up native Android chat and management application for **Hermes Agent**, built with **Jetpack Compose Material 3 Expressive (`1.5.0`)** and targeting the **canonical Hermes Gateway Webapp** contract exclusively.

---

## 1. Material 3 Expressive Design Laws for Hylo

Google's Material 3 Expressive research (46 studies, 18,000+ participants) found that well-applied shape contrast, spring physics, chromatic containers, and variable typography help users spot key UI actions up to **4x faster**. Field rollouts across 2025-2026 also revealed what happens when teams turn every expressive dial to maximum at once. Hylo enforces seven concrete design rules:

1. **One Expressive Hero Element Per Screen (The Expressiveness Budget):**
   - **Active Chat:** The floating composer dock (`HorizontalFloatingToolbar` + `SplitButtonLayout` + contrasting rounded-square action button). Message prose remains clean, borderless/low-noise, and fast to scan.
   - **Agents Hub:** The active Agent identity header (`MaterialShapes` polygon avatar + HCT chromatic container + `*Emphasized` variable display title).
   - **Routines & Host Hubs:** Dense operational tables, logs, and forms stay calm (`surface` / `surfaceContainerLow`) with standard motion so power-user tasks never feel sluggish.
2. **Physics-Based Motion (`MotionScheme`) with User Control:**
   - Default to `MotionScheme.expressive()` via `MaterialExpressiveTheme`.
   - Use **Spatial springs** (`defaultSpatialSpec()`, `fastSpatialSpec()`, `slowSpatialSpec()`) exclusively for geometry: position, size, corner morphing, sheet drag, and predictive back.
   - Use **Effects springs** (`defaultEffectsSpec()`, damping `1.0`, zero overshoot) exclusively for color, tint, elevation, and opacity transitions so colors never flash past their target.
   - Ship a **Calmer Motion** setting in Preferences that switches the app root to `MotionScheme.standard()` (damping `0.9`) and respects OS animator duration scale `0`.
3. **Shape Tension & State Morphing:**
   - Adopt the 9-step M3E corner scale (`extraSmall` 4dp, `small` 8dp, `medium` 12dp, `large` 16dp, `largeIncreased` 20dp, `extraLarge` 28dp, `extraLargeIncreased` 32dp, `extraExtraLarge` 48dp, `full`).
   - Use `ToggleButton` and `ButtonGroup` (`ExpandedRatio = 0.15f`) for 3-5 option selectors so selected options morph from tonal rounded-squares into high-contrast pills. Every shape morph MUST pair with a color and icon/label state change for low-vision accessibility.
   - Restrict the 35 `MaterialShapes` polygons (`Cookie9Sided`, `Sunny`, `SoftBurst`, `Clover4Leaf`, etc.) to **Agent avatars, milestone badges, and empty-state illustrations**. Never apply decorative polygons to text containers or list rows.
4. **Variable Typography Without Layout Shift:**
   - Bundle a single `GoogleSansFlex.ttf` variable font (`wght 1..1000`, `wdth 25..151`, `ROND 0..100`) paired with `JetBrainsMono` for code, diffs, terminal output, and JSON-RPC diagnostics.
   - Populate all 15 baseline M3 text roles plus all 15 `*Emphasized` twins (`displayLargeEmphasized` .. `labelSmallEmphasized`) at identical font sizes and line heights so toggling emphasis never causes vertical layout jitter.
5. **Vibrant Chromatic Containers & Per-Agent Identity:**
   - Support **Dynamic Wallpaper Color** (Android 12+), **Hylo Signature HCT**, and **Per-Agent HCT Seed Tinting** (via `MaterialKolor`).
   - Light schemes use M3E tone-30 `on*Container` roles on tone-90 containers (~7.2:1 contrast, clearing WCAG AA 4.5:1 and AAA 7:1). Dark schemes offer both tonal dark surfaces and a Pure-Black AMOLED surface mode, verified by automated contrast unit tests.
6. **Container Restraint on Lists:**
   - Use `SegmentedListItem` + `ListItemShapes` for short 3-7 item control/settings groups.
   - Keep 20+ row session lists, file trees, and log streams unsegmented with clean spacing rhythm so vertical density stays high.
7. **Quarantine Experimental M3E APIs:**
   - Wrap `@ExperimentalMaterial3ExpressiveApi` symbols (`MaterialShapes`, `Morph`, `LoadingIndicator`, `ContainedLoadingIndicator`) inside a single `:core:designsystem` boundary (`ExpressivePrimitives.kt`) so upstream signature tweaks touch one file.

---

## 2. Exemplar App Inspiration Matrix

| Exemplar App | Key M3E Strengths | Concrete Adaptation in Hylo |
| :--- | :--- | :--- |
| **Google Fitbit (2026 M3E Redesign)** | Calm presentation of dense telemetry, animated ring entry, `MaterialShapes` goal markers, snappy FAB collapse, stock M3E pull-to-refresh. | Token/quota rings (`session.account_usage`), context-window breakdown card (`session.context_breakdown`), and Host/Cron health telemetry. |
| **Tomato (`nsh07/Tomato`, FOSS)** | `Google Sans Flex` variable font, `MaterialKolor` HCT palettes, per-topic custom shape + color themes, Android 16 Live Updates. | Per-Agent custom `MaterialShapes` polygon + HCT seed hue identity, plus Android 16 `ProgressStyle` Live Update notifications for active turns. |
| **Androidify (`android/androidify`)** | Official Google DevRel Compose M3E sample: `MaterialExpressiveTheme`, `HorizontalFloatingToolbar`, `SharedTransitionLayout` container morphs. | Shared-element morphs from session/agent cards into live chat, and floating prompt-mode controls. |
| **Backdrops v6.0** | Squish-and-expand `HorizontalMultiBrowseCarousel`, wavy refresh, bold `*Emphasized` editorial search headers, tactile button morphs + haptics. | Skills Hub, Plugin catalog, Automation Blueprints carousels, and multi-image reply mosaics. |
| **Vibra / Rhythm / Gramophone** | Spring-driven shared docks where sheets grow directly from dock buttons and fold back under predictive back; wavy playback scrubbers. | Persistent Live Voice / Read-Aloud mini-pill expanding smoothly into the full Voice Stage with `LinearWavyProgressIndicator`. |
| **Gmail & Google Docs (M3E)** | Detached Search App Bar (nav/machine status + agent avatar flanking a thick search pill), `SplitButtonLayout`, pill swipe actions. | Top workspace bar, `SplitButtonLayout` prompt sender (Send + Steer/Queue/Background/`/btw`), and session row swipe-to-pin/archive pills. |
| **Hermes Mobile (`Hy4ri/hermes-mobile`)** | Strict Compose token mapping and automated contrast gates. | Automated WCAG contrast test suite in `:core:designsystem`, while upgrading the transport layer exclusively to the canonical Gateway Webapp. |

---

## 3. Canonical Hermes Gateway Webapp Architecture

Hylo targets **only** the supported Hermes Gateway Webapp (`hermes webapp` / `hermes gateway`, default `:9120`), excluding the deprecated standalone `hermes dashboard` (`:9119`) and `hermes serve` legacy contracts.

- **Authentication (`/auth/native/*`, `/api/auth/*`):**
  - `GET /api/status` & `GET /api/auth/providers` probe reachability and interactive sign-in providers (`nous`, `self-hosted` OIDC, `basic` password).
  - **RFC 8252 Native PKCE (`/auth/native/authorize` -> `http://127.0.0.1:<port>/cb` -> `POST /auth/native/token`):** Required for all gated logins (OAuth, OIDC, and gateway-brokered password login) because `webapp_sign_in.gave_native_app()` authorizes standalone `Authorization: Bearer` and `POST /auth/native/refresh` tokens exclusively on the native token path.
  - **Deployment Session Token:** Direct Keystore-backed bearer token entry (`HERMES_DASHBOARD_SESSION_TOKEN`) when `/api/auth/providers` is empty, verified via `GET /api/auth/me`.
- **Realtime Multiplexed Channel (`/api/ws`):**
  - Mint 30-second single-use ticket via `POST /api/auth/ws-ticket`.
  - Upgrade `/api/ws` with `Sec-WebSocket-Protocol: hermes-gateway-v1, hermes-gateway-ticket.<ticket>` (zero credentials in URLs).
  - Complete `gateway.ready` -> `client.hello` (`server_requests = true`, per-session `watermarks` & `session_epochs`, with `-32601` fallback to `client.capabilities` + `runtime.describe`).
- **Management Surface (`/api/*` + Gateway RPCs):**
  - 120 canonical JSON-RPC methods, 67 streaming events, 20 bidirectional `server_requests` (`approval`, `clarify`, `sudo`, `secret`, `vault.*`, `connection`), and 35+ HTTP REST routers (`/api/profiles/*`, `/api/model/*`, `/api/skills/*`, `/api/mcp/*`, `/api/tools/*`, `/api/cron/*`, `/api/fs/*`, `/api/git/*`, `/api/config/*`, `/api/env`, `/api/ops/*`, `/api/analytics/*`, `/api/audio/*`, `/api/cloud/*`).

---

## 4. Five-Wave Sub-Project Roadmap

Each wave follows its own **Design Spec -> Implementation Plan -> TDD Build & Verification Gate** cycle.

### Wave 1: Foundation, M3 Expressive Design System & Gateway Auth (Current)
- Multi-module Gradle scaffold (`:core:designsystem`, `:core:protocol`, `:core:security`, `:core:network`, `:core:database`, `:app`).
- `HyloExpressiveTheme` (`material3:1.5.0`), `GoogleSansFlex` + `JetBrainsMono`, 3-tier HCT palette engine + automated WCAG contrast tests, `MotionScheme` + `Calmer Motion` toggle, `ExpressivePrimitives` wrapper.
- Keystore AES-GCM token store, RFC1918/Tailscale CGNAT cleartext IP guard, RFC 8252 loopback PKCE broker + Deployment Session Token auth, singleflight token refresh, `/api/ws` subprotocol ticket dialer + `client.hello` engine.
- Adaptive Studio Deck shell (`ShortNavigationBar` / `WideNavigationRail` across **Chats**, **Agents**, **Routines**, **Host**), Onboarding & Machine Connection flow, and live Connection Health HUD.

### Wave 2: Expressive Chat, Turn Authority & Interactive Agent Cards
- Stored & active session picker (`session.list` cursor pagination, workspace filter, search, pinned section, pill swipe actions) + `SharedTransitionLayout` into live chat.
- High-craft prose timeline (`session.transcript`, streaming `message.delta`, Markdown, syntax-highlighted code blocks, LaTeX math, inline media/artifacts, collapsible reasoning, grouped tool-call pills with `LinearWavyProgressIndicator`).
- Floating M3E Composer Dock (`HorizontalFloatingToolbar` + `SplitButtonLayout` for Send / Steer / Queue / Background / `/btw`, model + reasoning effort pill, file/photo attach, slash command autocomplete, crash-durable Room outbox).
- History rewind/edit/regenerate (`truncate_before_row_id` + `confirm_truncate` + `survivor_user_row_ids`), filesystem checkpoints (`rollback.*`), context-window breakdown sheet, and interactive `server_requests` deck (`approval` with arming guard, `clarify` forms, `FLAG_SECURE` `secret`/`sudo`/`vault.*` sheets).

### Wave 3: Multi-Agent Studio, Group Rooms & Capabilities
- Agent/Profile switcher & full CRUD (`/api/profiles/*`, `SOUL.md` editor, per-agent model, custom `MaterialShapes` avatar + HCT seed hue picker, export/import, canonical Bot Chat).
- Multi-Bot Group Rooms (`groups.list`, `groups.create`, `groups.send`, `groups.log`, `groups.approve`, `groups.members.update`).
- Provider-aware Model & Routing Studio (`model.options`, MoA/fallback/auxiliary config, credential pool status, live `session.account_usage` quota rings).
- Skills Hub (`HorizontalMultiBrowseCarousel`, search/install/update/toggle/SKILL.md editor), Toolset toggles, Plugin catalog, and MCP Server + OAuth manager.

### Wave 4: Routines, Kanban, Workspace Git/Files & Host Control Plane
- Cron Routines CRUD, pause/resume/trigger, Automation Blueprints gallery (`/api/cron/blueprints`), and Cron Runs inbox.
- Native Kanban task board (`kanban.*`) with column transitions and task detail sheets.
- Host Workspace File Browser/Editor/Streaming Upload (`/api/fs/*`, `/api/files/*`) and Git Review/Stage/Diff/Commit/Push/PR/Worktree manager (`/api/git/*`).
- Subagent & Background Process Command Center (`subagent.list`/`tail`/`steer`/`interrupt`, `process.*`), Memory & Learning Graph viewer, Schema-driven Config + `.env` editor, Usage Analytics, Live Logs, and Doctor/Security Audit/Update controls.

### Wave 5: Android 16 System Integration
- Android 16 Live Updates (`Notification.ProgressStyle` + promoted ongoing notifications for in-flight turns and subagents) and high-priority background approval/clarify/secret alerts.
- Quick Settings tile (`TileService`) for instant Hylo chat launch, system Share Sheet target (`ACTION_SEND` / `ACTION_SEND_MULTIPLE` for text/URLs/images), and home-screen Material 3 Expressive widgets (Quick Launcher, Recent Chats, Teammates, and Living Brief).

### Wave 6: Spring-Morphing Voice Stage & Read-Aloud
- Persistent Read-Aloud / Live Voice mini-pill expanding via spatial springs into the full Voice Stage (`/api/audio/voice-live/*`, `/api/audio/transcribe-stream`, `/api/audio/speak-stream`, `MediaSession`, barge-in).
