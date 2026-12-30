# Hylo Play Store Submission Guide (`v1.21.0` / `versionCode 42`)

*Package ID:* `app.pixelmark.hylo`  
*Target SDK:* Android 16 (API 36), Min SDK: Android 10 (API 29), Compile SDK: Android 17 (API 37)<br>
*Build flavors:* `play` (Google Play submission) and `foss` (direct open-source distribution)<br>
*Artifacts:*
- `app/build/outputs/apk/play/release/app-play-release.apk` — build with `./gradlew :app:assemblePlayRelease` and upload to Play Console (Internal testing -> Production)
- `app/build/outputs/apk/foss/release/app-foss-release.apk` — build with `./gradlew :app:assembleFossRelease` for FOSS direct distribution (not the Play submission artifact)

*Assets in this folder:*
- [`icon-512x512.png`](icon-512x512.png) — 512×512 full-bleed PNG app icon
- [`feature-graphic-1024x500.png`](feature-graphic-1024x500.png) — 1024×500 PNG feature graphic

---

## 1. Pre-Upload Verification Checklist

1. **Push repository to GitHub before submitting:**
   - Ensure [`PRIVACY.md`](../../PRIVACY.md) is live on `main` so `https://github.com/jcrabapple/hylo/blob/main/PRIVACY.md` returns HTTP 200.
2. **Test the signed R8 build on device:**
   - Smoke-test the `play` flavor APK (`app/build/outputs/apk/play/release/app-play-release.apk`) via Play Internal Testing or `adb install` to verify onboarding, Nous Portal / gateway pairing, Bot Mode, streaming Markdown + code/table actions, Chat Settings live preview, and **Settings > About Hylo**.
   - Confirm the `play` flavor shows no indefinite keep-alive foreground service controls and its merged manifest contains **zero** `FOREGROUND_SERVICE_REMOTE_MESSAGING` references.
3. **16 KB Page Size Alignment (Android 15+ Play requirement):**
   - Verify with `zipalign -c -P 16 -v 4` on **both** `app/build/outputs/apk/play/release/app-play-release.apk` and `app/build/outputs/apk/foss/release/app-foss-release.apk`; all 64-bit native `.so` libraries bundled (`libandroidx.graphics.path.so`, `libdatastore_shared_counter.so`, `libsqliteJni.so` for `arm64-v8a` and `x86_64`) must report `0x4000` (16 KB) `PT_LOAD` ELF alignment.
4. **Update Screenshots (`docs/screenshots/`):**
   - Capture fresh `>= 1080px` portrait phone screenshots (2+ required, 4–8 recommended) showing the `v1.8.2` Minimalist Editorial chat screen, Bot Mode / Chats Hub, Reading & Typography settings, Agents Studio, and Routines/Kanban before uploading.

---

## 2. Main Store Listing Copy

- **App name (max 30 chars):** `Hylo`
- **Short description (78 / 80 chars):**
  `Native Material 3 Expressive Android client & control plane for Hermes Agent.`
- **Category:** Productivity *(or Tools)*
- **Tags:** Productivity, Developer tools, Artificial intelligence
- **Full description:**
  ```text
  Hylo is a native Android companion and full operational control plane for Hermes Agent.

  Designed with Material 3 Expressive motion, typography, and per-agent dynamic palettes, Hylo connects directly to your self-hosted Hermes Gateway or Nous Portal cloud agents with hardware-backed Keystore encryption.

  Key Features
  • Domain Teammates & Bot Mode: Switch effortlessly between Bot-First grouped conversations and Classic agent workspaces with direct teammate threads and routine inbox deliveries.
  • Editorial Chat & Reading Craft: Distraction-free edge-to-edge Markdown, proportional heading typography, calm code & link styling, per-card code wrapping, CSV/TSV table copy, LaTeX math, collapsible reasoning traces, persistent per-chat drafts, quick phrases & single-turn instruction cards, message-level starred replies with offline saved copies, a conversation minimap jump rail for long threads, stall recovery with queued model switching, on-device Read Aloud (TTS), segmented voice dictation, and customizable Reading & Typography settings with live preview.
  • Interactive Workflows (GenUI & Browser Handoff): Render native inline Living Boards with charts, KPIs, and interactive checklists; step in with FLAG_SECURE-protected Live Browser control when an agent hits login or verification; approve commands with deterministic two-step guardrails.
  • Routines, Triggers & Kanban: Manage scheduled cron jobs, event-driven triggers, draft workflow skills ("Teach Routine"), reusable "Save Task as Routine" variable templates, and native Kanban task boards.
  • Full Host Control Plane: Browse and edit workspace files, review Git diffs and branches, monitor subagents and background processes, inspect analytics and logs, and configure settings safely from your phone.
  • Android 16 Native Integration: Promoted Live Updates notifications, native Android Conversations Bubbles (Android 11+), per-routine alert controls, Quick Settings tile, Share Sheet target, read-only "Ask Hylo" text-selection menu action, and home-screen widgets.

  Privacy & Security First
  Hylo includes zero third-party analytics, ads, or trackers. Tokens are encrypted at rest in the Android Keystore, cloud backups of local data are disabled, and HTTPS/WSS is enforced by default (with explicit opt-in required for private LAN or Tailscale hosts).
  ```
- **What's New (`v1.21.0` Release Notes):**
  ```text
  • Added Offline Demo Mode ("Try demo" on first-run onboarding) with seeded Chats, GenUI Living Board, Agents, Routines/Kanban, Unified Inbox, and Host controls, simulated streaming replies, zero network egress, and one-tap clean exit.
  • Unified "One Door" Inbox combining results and digests with accurate single-source unread counts, composable Type/More filters, single category labels, and a separate read-neutral Activity view.
  • Fixed the Chats Hub session list showing the pull-to-refresh spinner during background updates.
  • Bundled Inbox fixes for artifact Files filtering, scoped explicit-ID mark-all-read, live snooze expiry, pending-mutation sync guards, global profile filtering, and clean unpair purging.
  ```

---

## 3. Privacy Policy & App Content Declarations

- **Privacy Policy URL:**
  `https://github.com/jcrabapple/hylo/blob/main/PRIVACY.md`
- **Ads:** No, app does not contain ads.
- **Target Audience:** 18+ / Not designed for children.
- **AI-Generated Content / User-Generated Content:**
  - Declare that Hylo connects to AI agents operated by the user on their paired Hermes Agent gateway or Nous Portal account.
  - Note in Play Console that the app connects to user-controlled AI infrastructure and includes interactive approval/guardrail controls plus server-side & client-side secret redaction, rather than public social feeds.

---

## 4. Data Safety Form Answers

Because Hylo has **no backend operated by the developer**, collects zero telemetry, and connects strictly to user-configured servers:

- **Does your app collect or share any of the required user data types?**
  - Declare data types according to Play Console's definition of **"collected" vs. "transferred only to user-configured endpoints / ephemeral authentication"**:
    - If declaring data sent to Nous Portal / paired gateways:
      - **App activity / Messages / Files & docs**: Sent directly to the user's configured Hermes Gateway (encrypted in transit via HTTPS/WSS; stored locally in device Room DB only; **not** collected by the developer and **not** shared with third parties).
      - **Authentication credentials (tokens/account info when using Nous Portal)**: Encrypted at rest in Android Keystore, ephemeral in transit, never shared with third parties, deletable by removing the host or clearing app data.
    - **Optional `RECORD_AUDIO` (Voice Dictation):** Requested at runtime only when the user taps or holds the composer microphone button. Audio is handled by the device's configured Android `SpeechRecognizer` / `RecognitionService` and transcribed into the local composer draft; Hylo does **not** record audio in the background, store audio files, or send audio to the developer.
    - **Zero** collection/sharing for Analytics, Advertising/Marketing, or Fraud/Third-party SDKs.
- **Security Practices:**
  - Is data encrypted in transit? **Yes** (HTTPS/WSS enforced by default; private HTTP requires explicit user opt-in for RFC1918/Tailscale addresses).
  - Do you provide a way for users to request that their data is deleted? **Yes** (removing a host in Manage Hosts or clearing app storage / uninstalling deletes all local sessions, preferences, and Keystore tokens; see `PRIVACY.md`).

---

## 5. App Access (Play Reviewer Test Instructions)

Hylo includes a built-in, zero-network Offline Demo Mode accessible directly from the first-run onboarding screen:

- In Play Console -> **App content -> App access**, select **"All functionality is available without special access"** if Hylo's offline demo fulfills review directly, OR if Play Console prompts for instructions because of the gateway setup screen, select **"All or some functionality in my app is restricted"**, choose **"No sign-in required / Demo mode"**, and paste this exact **421 / 500** character **Sign-in details** block (no trailing newline):

```text
No account, server, or network connection is required to review Hylo.

1. Launch Hylo. On the "Link your gateway" screen, tap "Try demo".
2. Explore all hubs offline: Chats (Markdown, code, LaTeX, interactive GenUI board), Agents, Routines/Kanban, Unified Inbox, and Host tabs.
3. Send any chat message to test simulated streaming replies.
4. Tap "Exit demo" in the demo banner to clear all demo data and return to setup.
```

---

## 6. Foreground Service Policy Compliance (`play` vs `foss` flavors)

### `play` flavor (Google Play submission)

- `ENABLE_KEEP_ALIVE_FGS=false` in `app/build.gradle.kts`.
- The `play` source set manifest (`app/src/play/AndroidManifest.xml`) does **not** declare `FOREGROUND_SERVICE_REMOTE_MESSAGING`, and the merged `playRelease` manifest must contain **zero** occurrences of `FOREGROUND_SERVICE_REMOTE_MESSAGING`.
- The indefinite *"Keep teammate alerts live"* foreground service (`HyloTeammateKeepAliveService`) is excluded from `play` builds. Notifications and routine refreshes use WorkManager periodic sync plus the WebSocket while the app is in the foreground.
- **Play Console -> App content -> Foreground service permissions:** select **"No, my app does not use foreground services"** for the Play artifact (no `remoteMessaging` FGS declaration or demo video is required). If a reviewer questionnaire asks about remote messaging, explain that the Play flavor intentionally omits the keep-alive FGS to comply with the `remoteMessaging` policy.

### `foss` flavor (direct open-source distribution)

The `foss` flavor retains the strictly opt-in keep-alive foreground service (`app/src/foss/AndroidManifest.xml` declares `FOREGROUND_SERVICE_REMOTE_MESSAGING` and `HyloTeammateKeepAliveService` with `foregroundServiceType="remoteMessaging"`). If distributing `foss` through a store that requires an FGS declaration, use:

- **Use-case explanation:**
  > Hylo includes an opt-in "Keep teammate alerts live" setting (disabled by default in Host > Config > Settings > Android 16 System) that lets users maintain a persistent WebSocket to their self-hosted or cloud Hermes AI agent gateway so real-time interactive tool approval prompts, browser takeover requests, and scheduled routine notifications arrive promptly while the app is backgrounded. Users control it with a dedicated switch and can stop the service directly from the ongoing notification's "Turn off" action.
- **Demo video steps (<= 20 seconds):**
  1. Open Hylo -> **Host > Config > Settings > Android 16 System**.
  2. Toggle **"Keep teammate alerts live"** on.
  3. Pull down the notification shade to show the low-priority ongoing notification with its **"Turn off"** button.
  4. Tap **"Turn off"** (or toggle the switch off) to show the foreground service stopping cleanly.
