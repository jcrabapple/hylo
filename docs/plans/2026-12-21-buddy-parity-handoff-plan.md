# Hylo Buddy-Parity Phased Build & Handoff Plan (`2026-12-21`)

*Authority:* Binding phased implementation contract for **Antigravity (`agy`)** based on the **Buddy** (`app.buddy.assistant`, v2.9.0 / v2.9.1) vs **Hylo** (`app.pixelmark.hylo`, `v1.9.5`, `aa2e558`) feature-parity audit, validated against the `v1.9.5` codebase.  
*Baseline:* `/var/home/jason/projects/Hylo` on `main` (`v1.9.5`, `versionCode = 21`, `minSdk = 29`, `targetSdk = 36`, `compileSdk = 37`, `play` + `foss` flavors).  
*Scope (Included):* Phases 1–3 (`B1` through `B5`, Play + FOSS) plus optional deferred Phase 4 (`B6`, strictly `foss`-only, requires explicit opt-in).  
*Explicitly Out of Scope:* On-device Alpine/proot Linux runtime, bundled agent CLIs, local 31 GB Qwen4 inference engine, and `AccessibilityService` phone-UI automation inside the `play` flavor (Google Play rejected Buddy for accessibility task automation).

---

## 1. Host Environment, Build & Codebase Invariants (Binding on Every Phase)

1. **JDK & Android SDK:** `java` is not on default `PATH`. Export before every Gradle command:
   ```sh
   export JAVA_HOME=/home/jason/.jdks/ms-21.0.9
   export ANDROID_HOME=/home/jason/Android/Sdk
   export PATH="$JAVA_HOME/bin:$PATH"
   ```
2. **Memory & Daemon Guard:** Aurora runs live services (host currently reports `62 GiB` RAM, `35 GiB` available). Check `free -h` first, run Gradle serially with:
   ```sh
   ./gradlew <tasks> --no-daemon --max-workers=1 -Dorg.gradle.parallel=false
   ```
   and run `./gradlew --stop` after verification. Never launch concurrent Gradle builds.
3. **TDD & Safety Discipline:**
   - Every behavioral change requires targeted unit/Compose tests that fail without the fix (red-check) and pass with it.
   - Never weaken or delete existing tests, never add lint baselines or `@Suppress` to hide real warnings, and never run repo-wide formatters (`ktlintFormat`).
   - Do not touch physical Android devices (`adb`) or live user services.
   - Commit each lane cleanly on a branch or `main` (`feat(hylo): B<N> ...`) after its lane gate passes. Do not push until full verification is green.
4. **Codebase Wiring Invariants (Verified on `v1.9.5`):**
   1. **Dual `ChatThreadScreen` call sites:** `StudioDeckShell.kt` invokes `ChatThreadScreen` in both compact (`~L479`) and wide/two-pane (`~L1272`) layouts. Every lane adding or changing `ChatThreadScreen` parameters MUST update both call sites.
   2. **Settings navigation & action chain:** The in-app path is **Host > Config > App Settings > Chat / Notifications** (not `Host > Config > Settings`). New toggles MUST wire end-to-end through `HyloPreferencesRepository.kt` -> `HostControlModels.kt` (`ChatSettingsAction` / `NotificationSettingsAction`) -> `StudioDeckViewModel.kt` -> `ChatSettingsSubScreen.kt` / `NotificationSettingsSubScreen.kt`.
   3. **Backward-compatible `ChatThreadViewModel` test constructor:** `ChatThreadViewModel` does not currently inject `HyloPreferencesRepository`, and 7 existing test suites construct it directly via its `internal constructor`. Keep any newly injected dependencies optional (default `null`) on that `internal constructor` so existing tests compile unchanged.
   4. **DataStore separation for high-churn data:** Keep large or frequently edited text payloads (such as `B1` drafts) out of the `UserPreferences` DataStore so typing never re-emits `UserPreferences` or triggers app-wide `HyloAppRoot` / `StudioDeckShell` recomposition.
   5. **Host removal cleanup parity:** `StudioDeckViewModel.removeMachine(machineId)` MUST purge any new per-machine persisted state (`B1` drafts and `lastActiveSession`).
   6. **M3E design laws (`docs/ROADMAP.md`):** Use `HyloMotion.effectsDefault` / `effectsFast`, 48dp minimum touch targets (`HyloMotion.MinimumTouchTarget`), `HyloExpressiveTheme` tokens, `Calmer Motion` support, and zero Bubble Soup.
5. **Distribution Flavor & Permission Matrix:**

| Phase | Lane | Flavors | New Permissions / Manifest Changes | Release Milestone |
| :--- | :--- | :--- | :--- | :--- |
| **Phase 1** | `B1`, `B2` | `play` + `foss` | None | Independently shippable |
| **Phase 2** | `B3` | `play` + `foss` | None (`HyloBubbleChatActivity` with `exported="false"`) | Independently shippable |
| **Phase 3** | `B4` | `play` + `foss` | `android.permission.RECORD_AUDIO` + `<queries>` (`TTS_SERVICE`, `RecognitionService`) + `PRIVACY.md` / `PLAY_STORE_SUBMISSION.md` updates | Independently shippable (Play Data Safety update) |
| **Phase 3** | `B5` | `play` + `foss` | None | Independently shippable |
| **Phase 4** *(Optional)* | `B6` | **`foss` only** | `BIND_NOTIFICATION_LISTENER_SERVICE` strictly in `app/src/foss/**` behind `BuildConfig.ENABLE_NOTIFICATION_RULES` | Deferred pending explicit opt-in |

Lanes `B1`–`B5` MUST carry zero restricted permissions (`SYSTEM_ALERT_WINDOW`, `BIND_ACCESSIBILITY_SERVICE`, `BIND_NOTIFICATION_LISTENER_SERVICE`).

---

## 2. Phase Roadmap & Full Verification Gate

### 4-Phase Overview

| Phase | Theme | Lanes | Flavors | New Permissions | Notes |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **Phase 1** | Chat Continuity & Turn Reliability | `B1` -> `B2` | `play` + `foss` | None | Highest-value quick wins; independently shippable. |
| **Phase 2** | Native Android System Surfaces | `B3` | `play` + `foss` | None | Signature Conversations Bubbles UX; Play-safe. |
| **Phase 3** | On-Device Voice & Reusable Task Workflows | `B4` -> `B5` | `play` + `foss` | `RECORD_AUDIO` (`B4`) | Includes mandatory privacy/Play doc updates and `BrowserRecordRedactor` integration. |
| **Phase 4** *(Optional, Deferred)* | FOSS Notification Automation | `B6` | `foss` only | `BIND_NOTIFICATION_LISTENER_SERVICE` (`foss` only) | Skip unless Jason explicitly opts in after Phases 1–3 stabilize. |

### Full Verification Gate (Run at Every Phase Exit & Final Gate)

```sh
./gradlew \
  :core:protocol:test \
  :core:database:testDebugUnitTest \
  :core:designsystem:testDebugUnitTest \
  :core:genui:testDebugUnitTest \
  :core:network:testDebugUnitTest \
  :core:security:testDebugUnitTest \
  :app:testFossDebugUnitTest :app:testPlayDebugUnitTest \
  :app:lintFossDebug :app:lintPlayDebug \
  --no-daemon --max-workers=1 -Dorg.gradle.parallel=false
```

Run `./gradlew --stop` afterward. Expect `BUILD SUCCESSFUL` with 0 test failures and 0 lint errors across both `foss` and `play` flavors.

---

## 3. Phased Implementation Specification

Execute serially across phases and lanes (`Phase 1: B1 -> B2` -> `Phase 2: B3` -> `Phase 3: B4 -> B5` -> optional `Phase 4: B6`) to avoid Gradle lock contention and overlapping edits in `ChatThreadScreen.kt`, `ChatThreadViewModel.kt`, `StudioDeckShell.kt`, and `HyloPreferencesRepository.kt`.

---

### Phase 1: Chat Continuity & Turn Reliability

*Scope:* Zero new permissions, `play` + `foss`, independently shippable.  
*Entry Gate:* Clean working tree on `main` (`v1.9.5` / `aa2e558` or later).  
*Exit Gate:* Full Verification Gate passes with 0 failures and 0 lint errors; zero new permissions in `play` or `foss` manifests.

#### Lane `B1`: Per-Chat Persistent Drafts & Resume Last Chat

*Priority:* P0 (quick win, zero new permissions)  
*Goal:* Never lose unsent composer text or eligible draft attachments across app switches, rotation, or process death, and return the user to their last active chat on cold launcher start without hijacking explicit deep links.

- **Owned Files:**
  - New: `core/database/src/main/kotlin/app/pixelmark/hylo/core/database/prefs/ChatDraftsRepository.kt` (+ Hilt dedicated `DataStore<Preferences>` binding in `:core:database`)
  - `core/database/src/main/kotlin/app/pixelmark/hylo/core/database/prefs/HyloPreferencesRepository.kt`
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/ChatThreadViewModel.kt`
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/ChatThreadScreen.kt`
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/ChatModels.kt`
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/ImageAttachmentEncoder.kt` *(only if attachment metadata serialization helpers are needed)*
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/shell/StudioDeckViewModel.kt`
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/shell/StudioDeckShell.kt` *(both compact and wide `ChatThreadScreen` call sites)*
  - `app/src/main/kotlin/app/pixelmark/hylo/MainActivity.kt`
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/host/HostControlModels.kt`
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/host/ChatSettingsSubScreen.kt`
- **Binding Decisions & Requirements:**
  1. **Draft key matches Hylo convention:** Key persisted drafts by **`(machineId, profileName, sessionId)`** matching `SessionDraftKey` and `sessionSettingsKey`, aliasing `activeSessionId` and `storedSessionId` cleanly.
  2. **Dedicated DataStore for drafts:** Store drafts in a **dedicated `DataStore<Preferences>`** (separate from the `UserPreferences` DataStore) so 300 ms debounced keystrokes never re-emit `UserPreferences` to `HyloAppRoot` / `StudioDeckShell`. Flush immediately on pause, stop, and session switch; clear on successful send. Enforce LRU eviction (**max 50 drafts**) and **max 16 KB UTF-8 per draft**.
  3. **Attachment survival rules:** `ChatThreadViewModel` already survives rotation and foldable configuration changes in memory. For **process death**, persist only metadata for already-uploaded `remoteAttachment` items or app-cache files (e.g., `CameraCaptureStorage`) — NEVER persist raw external `content://` URIs whose read grants expire across process restarts.
  4. **Pending new-chat migration:** Drafts composed while `isCreatingSession == true` MUST migrate cleanly into the persisted `(machineId, profileName, sessionId)` key when `attachPendingCreatedSession` binds the real `sessionId`.
  5. **Resume last chat:** Persist `lastActiveSession` (`machineId`, `profileName`, `sessionId`, `title`, `model`, `timestampMs`) in preferences, gated by a **"Resume last chat"** toggle in **Host > Config > App Settings > Chat** (default **ON**). On cold start (`savedInstanceState == null` and without `Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY`), wait until `primaryMachine` matches `lastActiveSession.machineId`, NEVER hijack explicit deep links (notifications, Share Sheet, QS tile, Widgets, `hylo://auth-complete`), and fall back silently to the Chats roster if the session no longer exists or is archived.
  6. **Host removal cleanup:** Update `StudioDeckViewModel.removeMachine(machineId)` to purge all persisted drafts and `lastActiveSession` belonging to the removed machine.
  7. Keep `ChatThreadViewModel`'s `internal constructor` backward-compatible (optional `null` defaults for new dependencies).
- **Required Tests:**
  - Save / restore / clear / 16 KB UTF-8 clamp / 50-entry LRU eviction / `(machineId, profileName, sessionId)` isolation.
  - `isCreatingSession` draft migration when the real `sessionId` attaches.
  - Process-death attachment filtering: retains `remoteAttachment` and cached local path items; drops expired external `content://` URIs.
  - Explicit deep-link intents and `FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY` override `lastActiveSession`.
  - `StudioDeckViewModel.removeMachine` purges drafts and `lastActiveSession` for the removed machine.

---

#### Lane `B2`: Wait-Time Indicator, Stall Fallback Recovery & Queued Model/Effort Switch

*Priority:* P1 (low effort, high reliability payoff)  
*Goal:* Make slow or stalled turns transparent and recoverable via fallback or model switching without losing conversation state.

- **Owned Files:**
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/ChatThreadViewModel.kt`
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/ChatThreadScreen.kt`
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/ChatModels.kt`
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/ChatModelEffortSheet.kt`
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/ChatToolTimeline.kt` *(if displaying wait text on the live status rail)*
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/shell/StudioDeckShell.kt` *(both compact and wide `ChatThreadScreen` call sites)*
  - Shared helper for `fallback_providers` parsing from host config alongside `AgentsStudioViewModel.parseFallbackProviders` *(e.g., extracted into a small shared file)*
- **Binding Decisions & Requirements:**
  1. **Elapsed wait indicator:** Track elapsed time from prompt dispatch / `MessageStart` until the first assistant `MessageDelta`, reasoning delta, tool event (`ToolStart` / `ToolProgress`), or `MessageComplete` / cancel. Display a subtle live status label (`Waiting for model… 14s`) using tabular numerals (`fontFeatureSettings = "tnum"`). Note that `streamReplies == false` is client-side UI buffering only, so ViewModel `MessageDelta` handling still clears wait state accurately.
  2. **Stall threshold (`60s`) with false-positive guards:** Pause/reset the stall timer whenever `isReasoningStreaming == true`, while any tool call is running, or while any `inlineServerRequests` / `activeSecretRequest` is awaiting user input (`Approval`, `Clarify`, `BrowserHandoff`, `Secret`).
  3. **Fallback action & Step 2 shortcut:** At `>= 60s` stalled, surface a compact, non-blocking **Try fallback** button (when host config `fallback_providers` or `SessionUsagePayload.fallbackModel` provides a candidate) and/or a **Switch model** button that opens `TwoStepModelEffortSheet` directly on Step 2. Add an `initialStep` parameter to `TwoStepModelEffortSheet` (currently hardcoded `choosingModel = false`).
  4. **Client-side queued model/effort switch vs explicit stall bypass:** Reconcile with existing `session.mutate` `status == "deferred"` handling in `ChatThreadViewModel`:
     - When the user picks a different model or reasoning effort in `TwoStepModelEffortSheet` while `isRunning == true`, do NOT interrupt the turn or send the switch RPC immediately. Queue it client-side, display a subtle `"Switches to <model> after this reply"` chip in `ChatModelEffortSheet` and the status bar, and dispatch the switch RPC exactly once on `MessageComplete` (still honoring `pendingExpensiveModelConfirmation` if the gateway requires confirmation).
     - Clear the queued switch on cancel, explicit user dismiss, or session switch/close.
     - **Bypass rule:** Explicitly tapping **Try fallback** / **Switch now** on the stall rail bypasses the queue — it interrupts (`stopTurn`) and switches immediately rather than queuing behind the stalled turn.
- **Required Tests:**
  - Wait-time transitions: start -> first delta clears label; reasoning streaming, running tool, or pending `server_request` pauses/resets stall counter; stall `>= 60s` surfaces fallback action; cancel clears state.
  - Queued switch while `isRunning == true` does NOT send an immediate RPC; `MessageComplete` triggers the switch exactly once; session close/cancel clears queued switch.
  - Stall **Try fallback** bypasses the queue, interrupts the turn, and dispatches the fallback switch immediately.
  - `TwoStepModelEffortSheet` opens directly on Step 2 when `initialStep` requests the model chooser.

---

### Phase 2: Native Android System Surfaces

*Scope:* Zero new permissions, `play` + `foss`, independently shippable.  
*Entry Gate:* Phase 1 complete and green.  
*Exit Gate:* Full Verification Gate passes including `R4HardeningTest` and `RoutineAndChatNotificationsTest`; zero new permissions.

#### Lane `B3`: Native Android Conversations Bubbles (`BubbleMetadata`)

*Priority:* P1 (signature UX win from Buddy, Play-Store-safe)  
*Goal:* Let users keep a Hermes teammate chat floating over any app using Android's official Conversations Bubbles API (Android 11+, API 30+) — zero `SYSTEM_ALERT_WINDOW`, zero `AccessibilityService`.

- **Owned Files:**
  - `app/src/main/AndroidManifest.xml`
  - New: `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/HyloBubbleChatActivity.kt`
  - `app/src/main/kotlin/app/pixelmark/hylo/system/notifications/HyloLiveUpdateManager.kt`
  - `app/src/main/kotlin/app/pixelmark/hylo/system/notifications/HyloNotificationActionReceiver.kt`
  - `app/src/main/kotlin/app/pixelmark/hylo/system/intent/HyloSystemIntents.kt`
  - `app/src/main/kotlin/app/pixelmark/hylo/HyloApplication.kt`
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/host/NotificationSettingsSubScreen.kt`
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/host/HostControlModels.kt`
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/shell/StudioDeckViewModel.kt`
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/shell/StudioDeckShell.kt` *(both compact and wide `ChatThreadScreen` call sites)*
  - `core/database/src/main/kotlin/app/pixelmark/hylo/core/database/prefs/HyloPreferencesRepository.kt`
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/ChatThreadScreen.kt` *(overflow action: "Open as bubble")*
- **Binding Decisions & Requirements:**
  1. **Manifest entry:** Register `HyloBubbleChatActivity` with `allowEmbedded="true"`, `resizeableActivity="true"`, `documentLaunchMode="always"`, `exported="false"`, `windowSoftInputMode="adjustResize"`, matching `MainActivity`'s theme.
  2. **Token verification & composition host:** Validate `EXTRA_INTERNAL_TOKEN` via `HyloSystemIntents.hasValidInternalToken` in `onCreate` and `onNewIntent` (immediately `finish()` on missing or invalid token). Provide the full set of `CompositionLocalProvider`s required by `ChatThreadScreen` (`LocalChatLinkPreviewFetcher`, `LocalLinkPreviewImageLoader`, `LocalGatewayMediaLoader`, `LocalHyloUrlOpener`, `LocalChatReadingTypography`, `LocalLinkPreviewsEnabled`, `LocalPairedGatewayOrigin`, `LocalGatewayMediaScope`, `LocalHyloSpotlightMenuState`), and trigger `GatewaySessionEngine.connect(machineId, force = false)` if disconnected on cold bubble open.
  3. **API 31+ `FLAG_MUTABLE` requirement:** Add `HyloSystemIntents.bubblePendingIntent(...)` using an **explicit** `Intent(context, HyloBubbleChatActivity::class.java)` with `PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE` (on API 31+, passing `FLAG_IMMUTABLE` to `BubbleMetadata` throws `IllegalArgumentException`). Keep `EXTRA_INTERNAL_TOKEN` attached.
  4. **Conversations Bubbles prerequisites:** Push a dynamic long-lived `ShortcutInfoCompat` via `ShortcutManagerCompat.pushDynamicShortcut(...)` with a stable ID derived from `machineId::profileName::sessionId`. Build `NotificationCompat.MessagingStyle` with a non-empty `Person` (`setKey`, `setName`, `setImportant(true)`), a compatible `IconCompat`, `setShortcutId(...)`, `NotificationCompat.CATEGORY_MESSAGE`, and `NotificationCompat.BubbleMetadata`.
  5. **Preserve `SEC-01` & existing notification tests:** Keep `VISIBILITY_PRIVATE`, sanitized `setPublicVersion(...)`, and `setAuthenticationRequired(true)` on inline actions. Do not regress existing `buildBackgroundReplyNotification` assertions in `R4HardeningTest` or `RoutineAndChatNotificationsTest`.
  6. **`ForegroundActivityTracker` isolation:** Track `HyloBubbleChatActivity` visibility separately from `MainActivity` (or scope notification suppression strictly to the bubbled `(machineId, sessionId)`) so expanding one floating chat bubble over another app does not globally cancel approval or reply notifications for other chats.
  7. **Opt-in gating & graceful fallback:** Gate behind an opt-in **"Enable chat bubbles"** toggle in **Host > Config > App Settings > Notifications** (default **OFF**) and an overflow action **"Open as bubble"** inside active chats on API 30+. Gracefully fall back to opening `MainActivity` on API 29 or when Bubbles are disabled at the OS level (`areBubblesAllowed` / `bubblePreference`).
- **Required Tests:**
  - Bubble notification builder: shortcut ID stability, `VISIBILITY_PRIVATE` + sanitized `publicVersion`, `MessagingStyle` `Person` present, and `FLAG_MUTABLE` explicit signed `PendingIntent`.
  - `HyloBubbleChatActivity` rejects unsigned and wrong-token intents (finishes immediately without attaching session).
  - Clean fallback to `MainActivity` on API 29 and when OS Bubbles are disabled.
  - `ForegroundActivityTracker` verifies an active bubble does not suppress approval alerts for other sessions.

---

### Phase 3: On-Device Voice & Reusable Task Workflows

*Scope:* `play` + `foss`; `B4` introduces `RECORD_AUDIO`, `<queries>` entries, and mandatory privacy/Play Store doc updates.  
*Entry Gate:* Phase 2 complete and green.  
*Exit Gate:* Full Verification Gate passes; `PRIVACY.md` and `docs/play-store/PLAY_STORE_SUBMISSION.md` updated and verified.

#### Lane `B4`: Per-Reply Read Aloud (On-Device TTS) & Segmented Dictation Voice Bar

*Priority:* P1 (aligns with existing Wave 6 Voice Stage roadmap)  
*Goal:* Ship practical, fast voice input/output immediately using Android's native `TextToSpeech` and `SpeechRecognizer`, behind clean interfaces so Hermes gateway `/api/audio/*` endpoints can plug in as a second provider later.

- **Owned Files:**
  - `app/src/main/AndroidManifest.xml`
  - `PRIVACY.md`
  - `docs/play-store/PLAY_STORE_SUBMISSION.md`
  - New package `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/voice/`:
    - `TtsEngine.kt`
    - `DictationEngine.kt`
    - `HyloLocalTtsController.kt`
    - `HyloVoiceInputController.kt`
    - `VoiceDictationBar.kt`
    - `SpeechMarkdownSanitizer.kt`
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/ChatThreadScreen.kt`
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/ChatThreadViewModel.kt`
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/shell/StudioDeckShell.kt` *(both compact and wide `ChatThreadScreen` call sites)*
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/host/ChatSettingsSubScreen.kt`
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/host/HostControlModels.kt`
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/shell/StudioDeckViewModel.kt`
  - `core/database/src/main/kotlin/app/pixelmark/hylo/core/database/prefs/HyloPreferencesRepository.kt`
- **Binding Decisions & Requirements:**
  1. **Manifest permission & Android 11+ `<queries>`:** Add `<uses-permission android:name="android.permission.RECORD_AUDIO" />` AND add `<queries>` intents for `android.intent.action.TTS_SERVICE` and `android.speech.RecognitionService` (mandatory under `targetSdk = 36` so package visibility does not cause `SpeechRecognizer.isRecognitionAvailable()` or TTS engine discovery to return false/empty).
  2. **Mandatory Privacy & Play Store doc updates:** Update `PRIVACY.md` Section 4 permissions table (remove the statement claiming Hylo does not request microphone permissions, disclose user-initiated `RECORD_AUDIO`, and note that Android `SpeechRecognizer` routes audio to the device's configured speech recognition service) and update `docs/play-store/PLAY_STORE_SUBMISSION.md` Data Safety / permissions checklist.
  3. **Per-reply Read Aloud:** Add a compact Play/Stop speaker button (48dp touch target) in the completed assistant turn action row. Implement `SpeechMarkdownSanitizer` to strip fenced code blocks, Markdown tables, inline URLs, Markdown formatting punctuation, and LaTeX delimiters into clean spoken text. Add Settings controls under **Host > Config > App Settings > Chat** for speech rate/voice and auto-stop on dictation. Never read aloud while dictation is `listening`; release TTS cleanly on `ON_STOP` / dispose.
  4. **Segmented `SpeechRecognizer` dictation voice bar:** Drive `SpeechRecognizer` strictly on the **Main thread**. Because Android `SpeechRecognizer` stops on silence timeouts and has no native pause/resume, model dictation explicitly as accumulated segments (`committedSegments: List<String>` + `livePartial: String`):
     - **Tap mic** -> live dictation bar with **Pause** (stops recognition & commits segment), **Resume** (starts a new listening cycle), **Undo** (pops last committed segment or discards live partial), and **Send / Insert**.
     - **Hold mic** -> talk while held; **slide up to lock** (auto-restarts across silence gaps until stopped); **slide left to cancel**.
     - **Audio safety & FOSS resilience:** Request `RECORD_AUDIO` strictly on first mic tap with clear rationale if denied. Pause cleanly on audio focus loss (`AudioFocusRequest`, e.g., incoming calls). Preserve whatever text already exists in the composer if STT fails or returns empty. When `SpeechRecognizer.isRecognitionAvailable(context)` is `false` (e.g., de-Googled FOSS ROMs), degrade gracefully with a clear non-crashing notice while keeping TTS available.
     - **360dp composer layout budget:** Fit the mic trigger cleanly inside `AutoExpandingComposerLayout` without crowding attach + slash + input + send/stop on 360dp phones (e.g., show mic in the trailing slot when the draft is empty, or as a compact 48dp trigger).
  5. **Wave 6 seam:** Keep `TtsEngine` and `DictationEngine` behind small interfaces so future `/api/audio/speak-stream` and `/api/audio/transcribe-stream` endpoints can plug in as selectable backends (`On this phone` / `Hermes`).
- **Required Tests:**
  - `SpeechMarkdownSanitizer`: fenced code blocks, GFM tables, inline URLs, formatting tokens, and LaTeX delimiters stripped cleanly.
  - Segmented dictation state machine: `idle -> listening -> paused -> resumed -> undo -> send`, locked auto-restart across silence, audio focus loss pauses instead of cancelling, STT error/empty result preserves composer draft, and unavailable `RecognitionService` degrades gracefully.
  - TTS auto-stops when dictation transitions into `listening`.
  - Manifest test verifying `RECORD_AUDIO` and `<queries>` entries for `TTS_SERVICE` and `RecognitionService`.

---

#### Lane `B5`: "Save Task as Routine" with Fill-in-the-Blank Variables

*Priority:* P2 (high leverage on top of Hylo's existing Routines / Cron / Teach Routine)  
*Goal:* Let users turn any successful chat task into a reusable, parameterized routine template — not just browser recordings.

- **Owned Files:**
  - New: `app/src/main/kotlin/app/pixelmark/hylo/ui/routines/RoutineTemplateEngine.kt` *(pure-Kotlin parser, validator, entity highlighter, and scrubber)*
  - New *(optional dedicated store)*: `core/database/src/main/kotlin/app/pixelmark/hylo/core/database/prefs/RoutineTemplatesRepository.kt` *(or `HyloPreferencesRepository.kt` if small and low-churn)*
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/ChatThreadScreen.kt` *(session/turn overflow: "Save as routine")*
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/shell/StudioDeckShell.kt` *(cross-tab handoff for Cron prefill and manual template launch)*
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/routines/RoutinesViewModel.kt`
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/routines/RoutinesModels.kt`
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/routines/CronRoutinesPane.kt`
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/routines/TeachRoutineSheets.kt` *(reuse existing review/save sheet patterns)*
- **Binding Decisions & Requirements:**
  1. **Entry point:** Add **"Save as routine"** to the session/turn overflow menu.
  2. **Secret scrubbing & reserved token isolation:** Scrub captured prompt text using `BrowserRecordRedactor.sanitizeDraftMarkdown` PLUS chat-specific scrubbing for `password=...`, `token=...`, and credentialed URLs (`https://user:pass@host`) BEFORE prefilling the save sheet. Explicitly reserve `{{vault:...}}` and `{{ask_user:...}}` tokens so the `{{variable_name}}` parser preserves them untouched and NEVER converts scrubbed secrets into editable plain-text defaults.
  3. **Placeholder parser & entity suggestions:** Parse `{{variable_name}}` placeholders with support for duplicate references, editable labels and defaults, missing-required-blank validation, and escaped `\{\{` / `\}\}` literals. Pre-highlight obvious concrete values (URLs, repo paths, dates/times) as optional removable blanks.
  4. **Save targets & cross-tab wiring:**
     - **One-tap manual routine template** (stored globally across paired hosts, bounded to **max 50 templates**, with selectable/default target profile): tapping **Run** opens a lightweight fill-in-the-blanks sheet, substitutes values, switches to Chats, opens a new chat with the target profile, and lets the user **Send now** or **Edit in composer** (never dispatching silently without review).
     - **Scheduled Cron job:** Add `pendingCronDraft` state to `RoutinesViewModel` so `StudioDeckShell` navigates to `TopLevelDestination.ROUTINES` / `RoutinesHubTab.CRON` and `CronRoutinesPane` opens its Cron creation sheet prefilled with name, scrubbed prompt, and profile.
- **Required Tests:**
  - `{{var}}` parser / validator / substitution: duplicate placeholders, missing required blanks, escaped braces, and untouched preservation of reserved `{{vault:...}}` / `{{ask_user:...}}` tokens.
  - Secret scrubbing on prefill: API tokens, JWTs, Luhn card numbers, `password=...`, `token=...`, and credentialed URLs (`user:pass@host`).
  - `pendingCronDraft` handoff state and template storage bounds (max 50 templates).

---

### Phase 4 (Optional, Deferred — **FOSS Flavor Only**): Notification Automation

*Status:* Deferred until Phases 1–3 ship and stabilize. Skip unless Jason explicitly opts in.  
*Play Store Gate:* MUST live strictly in `app/src/foss/**` (`ENABLE_NOTIFICATION_RULES = true` in `foss`, `false` in `play`). Zero `BIND_NOTIFICATION_LISTENER_SERVICE` in `app/src/main/AndroidManifest.xml`, `app/src/play/AndroidManifest.xml`, or any merged `play` manifest.

#### Lane `B6`: Notification-Triggered Automation Rules

*Priority:* P3 (optional, `foss`-only)

- **Owned Files:**
  - `app/build.gradle.kts` (`buildConfigField("boolean", "ENABLE_NOTIFICATION_RULES", "true" / "false")`)
  - `app/src/foss/**` (service, rule store, settings UI entry gated on `BuildConfig.ENABLE_NOTIFICATION_RULES`)
  - `app/src/test/kotlin/app/pixelmark/hylo/system/DistributionFlavorContractTest.kt`
- **Design Constraints:**
  1. Opt-in `NotificationListenerService` allowing user-defined rules (`app package` + `sender/title/text contains`).
  2. Three per-rule execution modes:
     - **Ask first** (high-priority approval notification before dispatching to Hermes)
     - **Countdown** (e.g., 15s cancellable notification with **Cancel** button before firing)
     - **Auto-run** (explicit warning on enable)
  3. **Prompt-injection guardrail:** Notification-triggered turns MUST attach a metadata flag requesting restricted tool scope if supported on gateway `prompt.submit` (otherwise prepend an explicit untrusted-notification warning header to the prompt) and still pass through Hylo's normal `ApprovalCard` for send/delete/payment actions.
  4. **Flavor isolation test:** Extend `DistributionFlavorContractTest.kt` to assert ZERO `BIND_NOTIFICATION_LISTENER_SERVICE` occurrences in `app/src/main/AndroidManifest.xml`, `app/src/play/AndroidManifest.xml`, and the merged `play` manifest; also verify the merged `playRelease` manifest contains zero references.

---

## 4. Handoff Execution Order & Per-Lane Reporting

- Execute serially: **Phase 1 (`B1 -> B2`) -> Phase 2 (`B3`) -> Phase 3 (`B4 -> B5`)**. Run the **Full Verification Gate** at each phase exit. Pause before **Phase 4 (`B6`)** unless Jason explicitly opts in.
- After each lane, report:
  1. Files changed
  2. Exact test / lint command & pass counts
  3. Any edge cases deferred or gateway API gaps discovered
