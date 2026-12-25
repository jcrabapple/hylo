<div align="center">

<img src="docs/assets/hylo-logo.svg" width="120" height="120" alt="Hylo logo" />

# Hylo

**Native Android Material 3 Expressive client and control plane for [Hermes Agent](https://github.com/NousResearch/hermes-agent)**

[![Android 10+](https://img.shields.io/badge/Android-10%2B%20(API%2029%E2%80%9337)-3DDC84?logo=android&logoColor=white)](app/build.gradle.kts)
[![Compose M3E](https://img.shields.io/badge/Compose%20M3E-1.5.0-6750A4?logo=jetpackcompose&logoColor=white)](gradle/libs.versions.toml)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.3.20-7F52FF?logo=kotlin&logoColor=white)](gradle/libs.versions.toml)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)
[![Release](https://img.shields.io/badge/Release-v1.19.3-purple)](CHANGELOG.md)
[![Privacy Policy](https://img.shields.io/badge/Privacy-PRIVACY.md-blue)](PRIVACY.md)

</div>

---

## Overview

Hylo (`app.pixelmark.hylo`) is a native Jetpack Compose Android companion and full operational control plane for the canonical **Hermes Gateway Webapp** (`hermes webapp` / `hermes gateway`). It pairs Material 3 Expressive motion, HCT per-agent theming, and Android 16 system integration with hardware-backed credential security and offline-resilient session delivery.

Hylo ships as two distribution flavors from the same source tree:
- **`play`** — Google Play submission build. `ENABLE_KEEP_ALIVE_FGS=false`; omits `FOREGROUND_SERVICE_REMOTE_MESSAGING` and the indefinite keep-alive foreground service.
- **`foss`** — direct open-source build. Retains the strictly opt-in *"Keep teammate alerts live"* foreground service (disabled by default).

---

## Screenshots

<table align="center">
  <tr>
    <td align="center" width="33%">
      <strong>Onboarding &amp; Login</strong><br>
      <img src="docs/screenshots/01-login-onboarding.png" width="240" alt="Link your gateway onboarding screen showing Nous Portal sign-in, gateway URL setup, and battery optimization guidance" />
    </td>
    <td align="center" width="33%">
      <strong>Chats Hub &amp; Teammates</strong><br>
      <img src="docs/screenshots/02-chats-hub.png" width="240" alt="Chats Hub displaying teammate chips, pinned threads, recent sessions, search pill, and frosted navigation bar" />
    </td>
    <td align="center" width="33%">
      <strong>Editorial Chat &amp; Markdown</strong><br>
      <img src="docs/screenshots/03-active-chat-editorial.png" width="240" alt="Editorial chat screen with bot-first header, provider badge, proportional Markdown headings, GFM table copy, code wrap toggle, and hairline context meter" />
    </td>
  </tr>
  <tr>
    <td align="center" width="33%">
      <strong>Inline GenUI Living Boards</strong><br>
      <img src="docs/screenshots/04-active-chat-genui.png" width="240" alt="Active chat embedding an inline native GenUI Living Board with KPIs, combo throughput chart, and interactive release gate checklist" />
    </td>
    <td align="center" width="33%">
      <strong>Multi-Agent Studio</strong><br>
      <img src="docs/screenshots/05-agents-studio.png" width="240" alt="Agents Studio displaying active polygon avatar hero card, Guardrails, SOUL.md, Living Board drawer, and teammate profiles" />
    </td>
    <td align="center" width="33%">
      <strong>Routines &amp; Kanban</strong><br>
      <img src="docs/screenshots/06-routines-kanban.png" width="240" alt="Routines hub showing native Kanban sprint columns, assignee chips, and priority task cards" />
    </td>
  </tr>
</table>

---

## Key Capabilities

- **Chats Hub & Streaming Timeline**
  - Unified live + stored session roster with pinned threads, search, **Cron** / **Other profiles** / **Archived** pill filters, swipe-to-pin/archive gestures, and dual M3E FABs (**New chat** + **New chat with agent**).
  - Live WebSocket (`hermes-gateway-v1`) streaming with CommonMark Markdown tables/strikethrough, syntax-highlighted code blocks, inline and display LaTeX math blocks, HTTPS link preview cards, collapsible thinking traces, and grouped tool pills using wavy progress indicators.
  - Floating frosted composer dock with split send modes (**Send**, **Steer**, **Queue**, **Background**, `/btw`), per-chat model & centered reasoning-effort picker, image attachments, slash-command autocomplete, automatic session titling, Room-backed crash-durable submission outbox, and checkpoint/transcript rewind.
  - Per-chat persistent drafts across app switches, rotation, and process death (dedicated DataStore with LRU bounds and cached/remote attachment survival), plus opt-in **Resume last chat** on cold start that never hijacks explicit deep links.
  - Live elapsed wait-time indicator (`Waiting for model…`), `60s` stall recovery with one-tap **Try fallback** / **Switch model**, and client-side queued mid-turn model/effort switching that applies cleanly on `MessageComplete`.
  - On-device **Read Aloud** (Android `TextToSpeech` with Markdown/code/URL/LaTeX sanitization and speech rate/voice controls under **Host > Config > App Settings > Chat**) and **segmented voice dictation** (`SpeechRecognizer` live dictation bar with Pause, Resume, Undo, Insert/Send, hold-to-talk slide-up lock, audio-focus pausing, and auto-stop of Read Aloud).
  - **Quick phrases & single-turn instruction cards** (`hylo_quick_phrases`, max 30 cards / 2 KB UTF-8 each, editable starters, pin/reorder/CRUD via the `+` attach sheet, send long-press menu, and **Host > Config > App Settings > Chat > Quick phrases**; armed instruction chips prepend once on send without mutating `SOUL.md` or system prompts).
  - **Message-level favorites (Starred replies)** (star user or assistant messages from the action bar, dedicated `hylo_message_favorites` DataStore up to 200 entries with offline saved Markdown copy and content-fingerprint IDs that survive transcript reloads, browse via **Starred in chat** or **Starred** in Classic/Bot-First Chats Hub with inline saved copy expansion and jump-to-message, purged on host removal).
  - **Conversation minimap jump rail** (non-blocking right-edge rail for 10+ turn threads with 2s idle auto-fade, user/assistant ticks, starred indicators, viewport thumb, and `tnum` scrub preview pill via the serialized scroll coordinator).
  - Bidirectional `server_requests` cards for command approvals (guarded by a 2-step arming control), structured clarifications, and `FLAG_SECURE` secret/vault sheets.
- **Native Inline GenUI (`:core:genui`)**
  - Renders `::blocks{id="<8hex>"}` Living Boards directly inside the chat timeline alongside fullscreen expand views, Compose Canvas charts, KPI grids, interactive checklists synced to `/api/plugins/hermes-genui/blocks/*`, and formula simulation blocks.
- **Multi-Agent Studio & Capabilities**
  - Create, clone, rename, export, and customize Agent profiles, edit `SOUL.md`, assign per-agent default models and polygon shapes/HCT colors, coordinate Multi-Bot **Group Rooms** (`groups.*`), manage **Models & Routing** (MoA, fallback, auxiliary tasks, credential pools, account usage gauges), browse **Skills**, toggle **Toolsets**, inspect **Plugins**, and configure **MCP Servers**.
- **Routines, Kanban & Host Control Plane**
  - Manage **Cron** jobs, **Blueprints**, **Inbox** runs, and native **Kanban** boards.
  - **Save Task as Routine** from any active chat overflow menu: automatically scrubs secrets into protected `{{vault:...}}` / `{{ask_user:...}}` tokens, suggests blanks for concrete URLs/dates/paths, saves reusable `{{variable:default}}` manual templates (global up to 50 templates with **Edit first** / **Send now**), and offers one-tap **Schedule Cron** prefill directly into **Routines > Cron**.
  - Full remote host control across **Workspace** (Files editor, multipart upload, Git stage/diff/commit/push/PR/worktrees), **Runtime** (Subagents, Background Processes, Memory & Learning Graph), **Config** (App Settings, Android 16 System controls, searchable schema config menus, raw YAML, `.env` secrets), and **Ops** (Analytics, Live Logs, Doctor, Security Audit, Hermes Update).
- **Android 16 Integration & Security**
  - Promoted Android 16 **Live Updates** (`Notification.ProgressStyle`), native **Android Conversations Bubbles** (`BubbleMetadata` on Android 11+, opt-in in **Host > Config > App Settings > Notifications** + **"Open as bubble"** in chat overflow, deep-linking to Android per-app bubble settings, zero `SYSTEM_ALERT_WINDOW`), high-priority approval alerts, Quick Settings tile, Android Share Sheet receiver (`text/plain` & `image/*`), read-only **Android text-selection menu** (`ACTION_PROCESS_TEXT` — **"Ask Hylo"** with target-agent picker, 16 KB UTF-8 clamp, draft flushing, never auto-sends, zero new permissions), and Material 3 Expressive Home Widgets (**Quick Launcher**, **Recent Chats**, **Teammates**, and **Living Brief**).
  - Hardware-backed Android Keystore AES-GCM token storage, RFC 8252 loopback PKCE broker + Deployment Session Token auth, singleflight token refresh, and a fail-closed cleartext policy (HTTPS everywhere; HTTP/WS allowed only after explicit opt-in and DNS resolution inside loopback, RFC1918, IPv6 ULA, or Tailscale CGNAT `100.64.0.0/10`).

---

## Architecture & Modules

| Module | Purpose |
| :--- | :--- |
| `:app` | Material 3 Expressive UI (`Chats`, `Agents`, `Routines`, `Host`), Hilt DI, Android 16 notifications, QS tile, Share receiver, and Home Widgets |
| `:core:protocol` | Canonical Hermes Gateway Webapp REST, JSON-RPC 2.0, and WebSocket models (`HyloJson`) |
| `:core:designsystem` | `HyloExpressiveTheme`, MaterialKolor HCT palettes, `Google Sans Flex` & `JetBrains Mono` typography, spatial/effects `MotionScheme`, haptics, and quarantined `ExpressivePrimitives` |
| `:core:security` | Android Keystore AES-GCM vault, RFC 8252 loopback PKCE server, and fail-closed `EndpointSecurityValidator` |
| `:core:database` | Room persistence (`MachineEntity`, `AgentProfileEntity`, `SessionSummaryEntity`, `PendingSubmissionEntity`) and dedicated DataStore stores for preferences, per-chat drafts, saved routine templates, quick phrases, and starred messages |
| `:core:network` | OkHttp stack with DNS-validated cleartext policy, singleflight token refresh, REST client, and multiplexed `/api/ws` `GatewaySessionEngine` |
| `:core:genui` | Tolerant GenUI AST parser, formula evaluator, safety filter, Compose Canvas charts, and interactive Living Board host |

---

## Prerequisites

- **JDK 21** (required to run Gradle/Kotlin Android builds)
- **Android SDK** targeting **API 36** (`minSdk = 29`, `targetSdk = 36`, `compileSdk = 37`)
- A reachable **Hermes Gateway Webapp** host (`hermes webapp` / `hermes gateway`, HTTPS tunnel or opt-in private LAN / Tailscale IP)

---

## Quick Start

1. **Clone the repository**

   ```bash
   git clone https://github.com/jcrabapple/hylo.git
   cd hylo
   ```

2. **Build a debug APK** (pick your distribution flavor)

   ```bash
   export JAVA_HOME=/path/to/jdk-21
   export ANDROID_HOME=/path/to/Android/Sdk
   ./gradlew :app:assembleFossDebug   # FOSS flavor (opt-in keep-alive FGS)
   ./gradlew :app:assemblePlayDebug   # Play flavor (no remote-messaging FGS)
   ```

3. *(Optional)* **Build a signed release APK**

   Signing properties are read from Gradle properties, gitignored `local.properties`, or environment variables (`HYLO_KEYSTORE_PATH`, `HYLO_KEYSTORE_PASSWORD`, `HYLO_KEY_ALIAS`, `HYLO_KEY_PASSWORD`). When omitted, the release tasks fall back to unsigned release builds.

   ```bash
   ./gradlew :app:assemblePlayRelease   # Play submission build
   ./gradlew :app:assembleFossRelease   # FOSS direct distribution build
   ```

4. **Install onto a device or emulator and connect**

   ```bash
   adb install -r app/build/outputs/apk/foss/debug/app-foss-debug.apk
   # or: adb install -r app/build/outputs/apk/play/debug/app-play-debug.apk
   ```

   Open **Hylo**, enter your Hermes Gateway URL (enable **Allow private LAN or Tailscale HTTP** under **Advanced network options** when connecting over plain LAN/Tailscale HTTP), tap **Check host**, and sign in via PKCE or Deployment Session Token.

---

## Verification

Run all unit test suites across every module plus Android Lint:

```bash
./gradlew \
  :core:protocol:test \
  :core:database:testDebugUnitTest \
  :core:designsystem:testDebugUnitTest \
  :core:genui:testDebugUnitTest \
  :core:network:testDebugUnitTest \
  :core:security:testDebugUnitTest \
  :app:testFossDebugUnitTest :app:testPlayDebugUnitTest \
  :app:lintFossDebug :app:lintPlayDebug
```

Expected result:
- `BUILD SUCCESSFUL` with **0** test failures, errors, or skipped cases across all 7 modules in both `foss` and `play` flavors.
- `app/build/reports/lint-results-fossDebug.txt` and `lint-results-playDebug.txt` report **0** lint errors.

---

## Troubleshooting

- **Cleartext HTTP connection rejected on LAN or Tailscale (`100.64.x.y`)**
  Hylo fails closed on cleartext traffic unless **Allow private LAN or Tailscale HTTP** is enabled in onboarding (or machine settings) *and* DNS resolves strictly to loopback, RFC1918, IPv6 ULA, or `100.64.0.0/10`. Public hosts must use `https://`.
- **Host check opens Deployment Session Token instead of OAuth/PKCE**
  When `/api/auth/providers` returns an empty provider list, Hermes Gateway is configured for token authentication; paste `HERMES_DASHBOARD_SESSION_TOKEN` in the `FLAG_SECURE` sheet to verify via `/api/auth/me`.
- **Live Updates appear as standard notifications on Android 16**
  Open **Host > Config > Settings > APP SETTINGS > Android 16 System > Live Updates Settings** and ensure promoted ongoing notifications and app notification permissions are enabled.
- **Gradle build fails with Java toolchain / class file errors**
  Verify `JAVA_HOME` points to JDK 21 (AGP `9.1.0` and Kotlin `2.3.20` require Java 17–21 runtime).

---

## License & Notices

- Licensed under the [MIT License](LICENSE).
- Privacy policy is documented in [PRIVACY.md](PRIVACY.md).
- Release history is tracked in [CHANGELOG.md](CHANGELOG.md).
- Bundled SIL Open Font License typefaces (`Google Sans Flex`, `JetBrains Mono`), CommonMark Java (BSD-2-Clause), MaterialKolor (MIT), and Apache-2.0 components are documented with full license texts in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
