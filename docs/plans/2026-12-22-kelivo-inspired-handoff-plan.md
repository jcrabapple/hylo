# Hylo Kelivo-Inspired Phased Build & Handoff Plan (`2026-12-22`)

*Authority:* Binding phased implementation contract for **Antigravity (`agy`)** based on the **Kelivo** (`Chevey339/kelivo`) vs **Hylo** (`app.pixelmark.hylo`, `v1.10.0`) feature review.  
*Baseline:* `/var/home/jason/projects/Hylo` on `main` (`v1.10.0`, `minSdk = 29`, `targetSdk = 36`, `compileSdk = 37`, `play` + `foss` flavors).  
*Scope (Included):* Phases 1–3 (`K1` through `K6`, Play + FOSS, zero new runtime or restricted permissions).  
*Explicitly Out of Scope:* BYO API keys / key rotation / proxies / Codex-Grok-Kimi sign-in, 24 search providers, on-device PRoot Linux sandbox, local MCP STDIO, client-side long-term memory pipeline, World Books (RP lorebooks), regex replacements, WebDAV/S3 backup, Cherry Studio/Chatbox import, `SYSTEM_ALERT_WINDOW` floating capsule, and wallpapers / frosted-glass bubble skins.

---

## 1. Host Environment, Build & Codebase Invariants (Binding on Every Phase)

1. **JDK & Android SDK:** `java` is not on default `PATH`. Export before every Gradle command:
   ```sh
   export JAVA_HOME=/home/jason/.jdks/ms-21.0.9
   export ANDROID_HOME=/home/jason/Android/Sdk
   export PATH="$JAVA_HOME/bin:$PATH"
   ```
2. **Memory & Daemon Guard:** Aurora runs live services. Check `free -h` first, run Gradle serially with:
   ```sh
   ./gradlew <tasks> --no-daemon --max-workers=1 -Dorg.gradle.parallel=false
   ```
   and run `./gradlew --stop` after verification. Never launch concurrent Gradle builds.
3. **TDD & Safety Discipline:**
   - Every behavioral change requires targeted unit/Compose tests that fail without the fix (red-check) and pass with it.
   - Never weaken or delete existing tests, never add lint baselines or `@Suppress` to hide real warnings, and never run repo-wide formatters (`ktlintFormat`).
   - Do not touch physical Android devices (`adb`) or live user services.
   - Commit each lane cleanly (`feat(hylo): K<N> ...`) after its lane gate passes. Do not push until full verification is green.
4. **Codebase Wiring Invariants (Verified on `v1.10.0`, `9de411e`):**
   1. **Dual `ChatThreadScreen` call sites:** `StudioDeckShell.kt` invokes `ChatThreadScreen` in both compact (`~L488`) and wide/two-pane (`~L1358`) layouts. Every lane adding or changing `ChatThreadScreen` parameters MUST update both call sites.
   2. **Third `ChatThreadScreen` host (`HyloBubbleChatActivity.kt`):** Since `B3` shipped in `v1.10.0`, `HyloBubbleChatActivity.kt` (`~L164`) hosts `ChatThreadScreen` too. Keep new parameters optional with safe defaults AND wire them in `HyloBubbleChatActivity.kt` where applicable.
   3. **Settings navigation & action chain:** The in-app path is **Host > Config > App Settings > Chat / Notifications**. New toggles or actions MUST wire end-to-end through `HyloPreferencesRepository.kt` -> `HostControlModels.kt` -> `StudioDeckViewModel.kt` -> `ChatSettingsSubScreen.kt` / `NotificationSettingsSubScreen.kt`. **Note:** `ChatSettingsPhase2Test.kt` has an exhaustive `when (action)` over `sealed interface ChatSettingsAction` and must be updated whenever adding a new variant.
   4. **Backward-compatible `internal constructor`s for unit tests:** `ChatThreadViewModel` (`9` direct test call sites), `StudioDeckViewModel` (`15` direct test call sites), and `ChatsHubViewModel` (`9` direct test call sites) are constructed directly in unit tests. Keep any newly injected repository dependencies optional (default `null`) on those `internal constructor`s.
   5. **Dedicated DataStore separation (match `B1` / `B5`):** `DatabaseModule.kt` already defines `@ChatDraftsDataStore` (`hylo_chat_drafts`) and `@RoutineTemplatesDataStore` (`hylo_routine_templates`). Add `@QuickPhrasesDataStore` (`hylo_quick_phrases`, `K2`) and `@MessageFavoritesDataStore` (`hylo_message_favorites`, `K3`) in `core/database/src/main/kotlin/app/pixelmark/hylo/core/database/di/DatabaseModule.kt` and repositories under `core/database/src/main/kotlin/app/pixelmark/hylo/core/database/prefs/`. Do not bloat `UserPreferences` or add unnecessary Room migrations.
   6. **Shared media save/share helpers:** `GatewayMediaLoader.kt` already contains `saveImageToDeviceGallery`, `saveImageToShareCache`, and `shareDecodedGatewayMedia`, backed by `app/src/main/res/xml/hylo_file_paths.xml`'s `shared_media/` cache path. Extract/reuse a shared byte-level PNG save/share helper for `K5` and `K6`.
   7. **Offline `androidx.webkit` availability (`K5`):** `androidx.webkit:webkit:1.18.0` is already cached in `~/.gradle/caches/modules-2/files-2.1/androidx.webkit/webkit/1.18.0` with zero uncached transitive dependencies, enabling `WebViewAssetLoader` offline.
   8. **In-app open-source notices parity (`K5`):** `AboutHyloSubScreen.kt` mirrors `THIRD_PARTY_NOTICES.md` (`HYLO_OPEN_SOURCE_NOTICES` + `HYLO_FULL_LICENSE_TEXTS`); `K5` MUST update both when bundling `mermaid.min.js`.
   9. **Android ART ICU regex safety:** Any new regex containing literal closing braces MUST escape `\}` (`PatternNative.compileImpl` rejects unescaped `}`). Add a reflection-based test if adding regex helpers.
   10. **Host removal cleanup parity:** `StudioDeckViewModel.removeMachine(machineId)` MUST purge any new per-machine persisted state (`K3` message favorites via `messageFavoritesRepository?.clearForMachine(machineId)`).
   11. **M3E design laws:** Use `HyloMotion.effectsDefault` / `effectsFast`, 48dp minimum touch targets (`HyloMotion.MinimumTouchTarget`), `HyloExpressiveTheme` tokens, and `LocalHyloCalmerMotion` reduced-motion support.
5. **Distribution Flavor & Permission Matrix:**

| Phase | Lane | Flavors | New Permissions / Manifest Changes | Release Milestone |
| :--- | :--- | :--- | :--- | :--- |
| **Phase 1** | `K1` | `play` + `foss` | `<intent-filter>` for `ACTION_PROCESS_TEXT` on `MainActivity` (zero permissions) | Independently shippable |
| **Phase 1** | `K2` | `play` + `foss` | None | Independently shippable |
| **Phase 2** | `K3` | `play` + `foss` | None | Independently shippable |
| **Phase 2** | `K4` | `play` + `foss` | None | Independently shippable |
| **Phase 3** | `K5` | `play` + `foss` | None (bundled local `mermaid.min.js` asset + `THIRD_PARTY_NOTICES.md` update) | Independently shippable |
| **Phase 3** | `K6` | `play` + `foss` | None (uses existing MediaStore / `FileProvider` share pattern) | Independently shippable |

All 6 lanes carry zero new runtime or restricted permissions.

---

## 2. Phase Roadmap & Full Verification Gate

### 3-Phase Overview

| Phase | Theme | Lanes | Flavors | Risk | Notes |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **Phase 1** | Quick Input & Prompt Framing | `K1` -> `K2` | `play` + `foss` | Low | Fast, high-frequency everyday wins. |
| **Phase 2** | Long-Thread Recall & Navigation | `K3` -> `K4` | `play` + `foss` | Low-Med | Makes long agent sessions easy to revisit and scrub. |
| **Phase 3** | Rich Output & Single-Message Sharing | `K5` -> `K6` | `play` + `foss` | Medium | `K5` requires strict WebView sandboxing + offline assets. |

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

Execute serially across phases and lanes (`K1` -> `K2` -> `K3` -> `K4` -> `K5` -> `K6`) to avoid Gradle lock contention and overlapping edits in `ChatThreadScreen.kt`, `ChatThreadViewModel.kt`, `MarkdownContent.kt`, and `StudioDeckShell.kt`.

---

### Phase 1: Quick Input & Prompt Framing

*Scope:* Zero new permissions, `play` + `foss`, independently shippable.  
*Entry Gate:* Clean working tree on `main` (`v1.10.0`).  
*Exit Gate:* Full Verification Gate passes with 0 failures and 0 lint errors.

#### Lane `K1`: Android Text-Selection Menu (`ACTION_PROCESS_TEXT`)

*Priority:* P0 (smallest change, highest everyday leverage)  
*Goal:* Highlight text in any Android app, tap **Ask Hylo**, and land in a new chat draft (with target agent picker matching Share Sheet) without losing any existing unsent draft.

- **Owned Files:**
  - `app/src/main/res/values/strings.xml` (`process_text_ask_hylo`)
  - `app/src/main/AndroidManifest.xml`
  - `app/src/main/kotlin/app/pixelmark/hylo/MainActivity.kt`
  - `app/src/main/kotlin/app/pixelmark/hylo/system/intent/HyloSystemIntents.kt`
- **Concrete API & Schema Specification:**
  - `enum class StartNewChatSource { INTERNAL, SHARE_SHEET, PROCESS_TEXT }` in `HyloSystemIntents.kt`.
  - Extend `HyloSystemAction.StartNewChat` with backward-compatible defaults:
    - `val source: StartNewChatSource = StartNewChatSource.INTERNAL`
    - `val textWasTruncated: Boolean = false`
  - `const val MAX_SHARED_TEXT_UTF8_BYTES: Int = ChatDraftsRepository.MAX_DRAFT_BYTES` (`16 * 1024`).
  - `internal fun clampSharedTextUtf8(raw: String?): Pair<String?, Boolean>` reuses `ChatDraftsRepository.truncateUtf8Bytes` so multi-byte code points / surrogate pairs are never split.
  - Manifest `<intent-filter android:label="@string/process_text_ask_hylo">` on `MainActivity` matching `android.intent.action.PROCESS_TEXT`, `android.intent.category.DEFAULT`, `<data android:mimeType="text/plain" />`.
  - `clearConsumedSystemAction(intent)` handles `Intent.ACTION_PROCESS_TEXT` and strips `Intent.EXTRA_PROCESS_TEXT` and `Intent.EXTRA_PROCESS_TEXT_READONLY`.
  - In `MainActivity.HyloAppRoot`:
    - Flush any existing draft (`chatThreadViewModel.flushCurrentDraft()`) before creating the new session so no unsent draft is ever lost.
    - Unified confirmation `AlertDialog` for both Share Sheet and Process Text (`"Ask @$selectedProfile"` vs `"Share to a new chat with @$selectedProfile?"`) with a horizontal `FilterChip` agent picker (`48dp` min height, test tag `incoming_chat_profile_chip_<profile>`) when `deckState.profiles.size > 1`, plus a subtle caption when `textWasTruncated == true`.
    - Pass `draftTextOverride = action.initialText` to `openCreatedSession(...)` and call `flushCurrentDraft()` immediately (also toast `"Selection trimmed to 16 KB"` when truncated); never auto-send.
- **Binding Decisions & Requirements:**
  1. **Manifest intent-filter:** On `MainActivity`, add an `<intent-filter>` with `android.intent.action.PROCESS_TEXT`, `android.intent.category.DEFAULT`, and `<data android:mimeType="text/plain" />`. Use a clean label (`@string/process_text_ask_hylo`, e.g., `"Ask Hylo"`).
  2. **Read-only handling:** Always treat incoming text as read-only even when `Intent.EXTRA_PROCESS_TEXT_READONLY` is `false`. Never call `setResult(RESULT_OK, ...)` to overwrite text in the source app.
  3. **Input clamping & hygiene:** Read `Intent.EXTRA_PROCESS_TEXT` via `getCharSequenceExtra(...)`, convert safely to `String`, trim blank-only payloads (graceful no-op), and clamp to the composer's safe UTF-8 cap (`16 KB`, matching `B1` drafts) with a subtle toast/snackbar notice when truncated.
  4. **Reuse Share Sheet flow:** Route through the same agent-picker / pending-new-chat draft path used by `ACTION_SEND` `text/plain` in `MainActivity.kt` so behavior is consistent, explicit deep links still take precedence over `lastActiveSession` (`B1`), and `singleTop` `onNewIntent` works cleanly.
  5. **Do not auto-send:** Populate the composer draft so the user can add context (e.g., `"Summarize this"` or `"Fix this error"`) before sending.
- **Required Tests:**
  - Parsing `ACTION_PROCESS_TEXT` with normal text, empty/whitespace text, null extra, and oversized `>16 KB` text (clamped cleanly).
  - Explicit `ACTION_PROCESS_TEXT` intent overrides `lastActiveSession` cold-start resume.
  - Read-only guarantee: no mutation of source `Intent` result.

---

#### Lane `K2`: Lightweight Quick Phrases & Instruction Cards

*Priority:* P1 (low effort, complements `B5` Saved Routine Templates)  
*Goal:* Give users fast, one-tap composer snippets and single-turn instruction framing cards right above the keyboard without opening **Routines > Cron**.

- **Owned Files:**
  - `core/database/src/main/kotlin/app/pixelmark/hylo/core/database/di/DatabaseModule.kt` (`@QuickPhrasesDataStore`, `hylo_quick_phrases`)
  - New: `core/database/src/main/kotlin/app/pixelmark/hylo/core/database/prefs/QuickPhrasesRepository.kt`
  - New: `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/QuickPhrasesSheet.kt`
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/ChatModels.kt`
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/ChatThreadViewModel.kt`
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/ChatThreadScreen.kt`
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/HyloBubbleChatActivity.kt` *(wire 6 quick-phrase callbacks)*
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/shell/StudioDeckUiState.kt`
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/shell/StudioDeckViewModel.kt`
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/shell/StudioDeckShell.kt` *(both compact and wide `ChatThreadScreen` call sites + Settings-opened `QuickPhrasesSheet`)*
  - `app/src/main/kotlin/app/pixelmark/hylo/MainActivity.kt` *(collect `quickPhrases` & pass callbacks to `StudioDeckShell`)*
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/host/HostControlModels.kt` (`ChatSettingsAction.OpenQuickPhrases`, `HostControlTestTags.CHAT_QUICK_PHRASES_ROW`)
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/host/ChatSettingsSubScreen.kt`
  - `app/src/test/kotlin/app/pixelmark/hylo/ui/chat/ChatSettingsPhase2Test.kt` *(exhaustive `when` update)*
- **Concrete API & Schema Specification:**
  - `@Serializable enum class QuickPhraseKind { SNIPPET, INSTRUCTION }`
  - `@Serializable data class QuickPhrase(val id: String = UUID.randomUUID().toString(), val title: String, val content: String, val kind: QuickPhraseKind = QuickPhraseKind.SNIPPET, val isPinned: Boolean = false, val sortOrder: Int = 0, val updatedAtEpochMs: Long = 0L)`
  - Limits: `MAX_PHRASES = 30`, `MAX_PHRASE_CONTENT_BYTES = 2 * 1024` (UTF-8 clamp via `ChatDraftsRepository.truncateUtf8Bytes`), `MAX_PHRASE_TITLE_CHARS = 60`.
  - One-time idempotent starter seed controlled by `KEY_QUICK_PHRASES_SEEDED` (`booleanPreferencesKey("quick_phrases_seeded")`) so deleting all 5 starter cards (`Concise`, `Cite sources`, `Code diff only`, `Summarize this`, `Explain error`) persists an empty list and never re-seeds.
  - Pure prompt helpers in `ChatThreadViewModel.kt`:
    - `composePromptWithInstruction(instruction: QuickPhrase?, userText: String): String` -> `"[Instruction: ${instruction.content.trim()}]\n\n$userText"` (applied once in `sendPrompt` / `steerTurn` when `fromComposer == true`, skipped for `/btw` & `/bg`, never mutating `SOUL.md` or system prompt; cleared on send and on session switch).
    - `appendSnippetToDraft(existingDraft: String, snippetContent: String): String` (preserves existing draft text).
  - UI entry points: `"Quick phrases"` row in `ChatAttachOptionsSheet` + `"Quick phrases"` item in composer send long-press menu + `"Quick phrases"` row in `ChatSettingsSubScreen` (`ChatSettingsAction.OpenQuickPhrases -> StudioDeckViewModel.openQuickPhrasesSheet()`).
  - Armed instruction chip: compact dismissible pill (`48dp` touch target) above `FloatingComposerDock`; tapping opens `QuickPhrasesSheet` to swap cards.
- **Binding Decisions & Requirements:**
  1. **Clear separation from `B5`:** `RoutineTemplatesRepository` handles full multi-step parameterized `{{variable}}` tasks that can become cron jobs. `QuickPhrasesRepository` holds short, fast composer helpers with two kinds:
     - `SNIPPET` — inserts text into the composer at cursor/end.
     - `INSTRUCTION` — attaches as a removable single-turn chip above the composer (e.g., `"Concise"`, `"Cite sources"`, `"Show code diff only"`) and is prepended cleanly on send (never mutating the saved `SOUL.md` or system prompt).
  2. **Dedicated DataStore:** Store in `hylo_quick_phrases` (max **30** entries, max **2 KB** per entry). Seed a small set of **editable/deletable** starter cards on first open (no forced read-only items), and support add, edit, delete, and reorder or pin-to-top.
  3. **Composer ergonomics:** Keep the composer calm. Trigger via a compact chip/icon inside the existing composer action menu (or slash autocomplete), not a permanent extra row of pills. When an `INSTRUCTION` card is armed, render a single compact dismissible pill with `48dp` touch target slop.
  4. **Settings management:** Add a **Quick phrases** entry under **Host > Config > App Settings > Chat** that opens the same manager sheet used by the composer popover.
  5. **Draft interaction:** Armed `INSTRUCTION` chip clears on successful send; `SNIPPET` text becomes part of the normal `B1` draft.
- **Required Tests:**
  - `QuickPhrasesRepository`: CRUD, 30-entry cap, 2 KB clamp, `SNIPPET` vs `INSTRUCTION` serialization round-trip, default seed idempotency.
  - `ChatThreadViewModel`: inserting a `SNIPPET` preserves existing draft text; arming/removing an `INSTRUCTION` chip prepends it once on send and clears after send.

---

### Phase 2: Long-Thread Recall & Navigation

*Scope:* Zero new permissions, `play` + `foss`, independently shippable.  
*Entry Gate:* Phase 1 complete and green.  
*Exit Gate:* Full Verification Gate passes with 0 failures and 0 lint errors.

#### Lane `K3`: Message-Level Favorites (Starred Replies)

*Priority:* P0 (high value in long agent threads)  
*Goal:* Let users star individual replies (not just pin whole chats) and browse/jump back to them from either the active chat or the Chats Hub.

- **Owned Files:**
  - `core/database/src/main/kotlin/app/pixelmark/hylo/core/database/di/DatabaseModule.kt` (`@MessageFavoritesDataStore`, `hylo_message_favorites`)
  - New: `core/database/src/main/kotlin/app/pixelmark/hylo/core/database/prefs/MessageFavoritesRepository.kt`
  - New: `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/StarredMessagesSheet.kt`
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/ChatModels.kt`
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/ChatThreadViewModel.kt`
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/ChatThreadScreen.kt`
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/HyloBubbleChatActivity.kt`
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/ChatsHubScreen.kt` *(Classic `ChatsFilterChipRow` entry)*
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/BotModeChatsContent.kt` *(Bot-First header/filter entry)*
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/shell/StudioDeckViewModel.kt` *(including `removeMachine` purge via `messageFavoritesRepository?.clearForMachine(machineId)`)*
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/shell/StudioDeckShell.kt` *(both compact and wide `ChatThreadScreen` call sites)*
- **Concrete API & Schema Specification:**
  - `@Serializable data class StarredMessageRecord(val machineId: String, val profileName: String, val sessionId: String, val sessionTitle: String, val messageId: String, val role: String, val excerpt: String, val fullMarkdown: String, val starredAtMs: Long, val rowId: Long? = null)`
  - Limits: max `200` entries (oldest eviction by `starredAtMs`), `excerpt` plain-text clamped to `1,000` chars, `fullMarkdown` UTF-8 clamped to `16 KB`.
  - **Stable reload identity invariant:** Live streaming turns use `itemKey = "turn_<turnId>"` / `"user_<submissionId>"`, while reloaded transcripts use `"tx_ast_<rowId>"` / `"snap_ast_<rowId>"`. `K3` MUST key `messageId` by a deterministic content fingerprint `fp:<role>:<sha256_16>:<occurrenceIdx>` (with optional `rowId` fallback) computed identically on both live turns and reloaded transcripts so stars survive reloads and reconnects.
- **Binding Decisions & Requirements:**
  1. **Dedicated DataStore (no Room migration):** Store favorites in `hylo_message_favorites` keyed by `(machineId, profileName, sessionId, messageId)`, capped at **200** entries with oldest-eviction on overflow.
  2. **Stored snapshot fields:** `machineId`, `profileName`, `sessionId`, `sessionTitle`, `messageId`, `role`, `excerpt` (plain-text sanitized, clamped to `1,000` chars), `fullMarkdown` (clamped to `16 KB` so starred items remain readable offline even if the session page hasn't loaded), `starredAtMs`.
  3. **In-chat action:** Add a quiet **Star / Unstar** icon button to the existing message action bar (matching Copy / Read Aloud style, `48dp` touch target) with subtle haptic feedback.
  4. **Browse & jump UX:**
     - Active chat overflow: **Starred in chat** (shows count when `> 0`) opens `StarredMessagesSheet` scoped to the current thread.
     - Chats Hub filter pill or overflow: **Starred** opens `StarredMessagesSheet` across all chats for the active machine.
     - Tapping a starred item jumps directly to that session and scrolls to `messageId` if currently loaded; if older history isn't loaded yet, offer an inline **View saved copy** expansion + **Open session** fallback.
  5. **Host removal cleanup:** `StudioDeckViewModel.removeMachine(machineId)` MUST delete all favorites matching `machineId`.
- **Required Tests:**
  - `MessageFavoritesRepository`: toggle on/off, `(machineId, profileName, sessionId, messageId)` isolation, 200-entry cap eviction, excerpt/content clamping, `removeMachine` purge.
  - `ChatThreadViewModel`: starring reflects immediately in `uiState`, survives reload, and toggling off removes cleanly.
  - `StarredMessagesSheet`: empty state, per-chat vs global scope filtering, jump callback invocation.

---

#### Lane `K4`: Conversation Minimap / Jump Rail for Long Threads

*Priority:* P1 (big ergonomics win for 100+ turn agent debugging/planning threads)  
*Goal:* Add a subtle, non-blocking right-edge jump rail for long conversations that lets users scrub directly to any turn without endless scrolling.

- **Owned Files:**
  - New: `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/ConversationMinimapRail.kt`
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/ChatThreadScreen.kt`
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/ChatModels.kt` *(lightweight `MinimapMarker` model if needed)*
- **Concrete API & Scroll Coordinator Specification:**
  - `const val MINIMAP_MIN_TURNS: Int = 10`
  - `data class MinimapMarker(val timelineIndex: Int, val listIndex: Int, val fraction: Float, val isUser: Boolean, val isStarred: Boolean, val turnNumber: Int, val previewLabel: String)`
  - Pure helpers: `buildMinimapMarkers(timeline, headerOffset, starredMessageIds)` and `resolveMinimapTargetIndex(fraction, totalItems)`.
  - Extend `ChatThreadScreen.kt`'s single serialized `LaunchedEffect(sessionScrollEpoch, listState)` scroll executor with a `ChatJumpToIndexRequest(id, targetIndex, animated)` so both `K4` minimap drags and `K3` jump-to-starred requests share one serialized path and never race `MutatorMutex` or bottom-pinning.
- **Binding Decisions & Requirements:**
  1. **Visibility threshold:** Only show the minimap when visible timeline turns `>= 10` (keeps short chats completely clean and quiet).
  2. **Scroll-state harmony (`v1.9.2` invariant):** Read directly from `LazyListState` and route jumps through the **existing serialized scroll coordinator** in `ChatThreadScreen.kt` so minimap drags never fight bottom-pinning or `MutatorMutex`. Respect `LocalHyloCalmerMotion` / system reduced motion (`scrollToItem` when reduced motion is active).
  3. **Visual language:**
     - Thin right-edge rail (`~18dp` visual width with `40–48dp` interactive drag zone only when engaged or scrolled up; do not block message text selection or horizontal code scrolling).
     - Color-coded ticks using `HyloExpressiveTheme` tokens: user prompts (primary accent, slightly wider), assistant replies (subtle `onSurfaceVariant`), starred replies (`K3`, tiny amber/tertiary dot if present), and active viewport thumb indicator.
     - Fades out gently after `~2s` of scroll idle and reappears while scrolling or touching the rail (`HyloMotion.effectsFast`).
  4. **Scrub preview pill:** While dragging the rail, display a compact floating label (`Turn 14 / 32 · "Fix gradle…"` using `tnum` tabular numerals) offset left of the finger so it isn't occluded.
- **Required Tests:**
  - Marker mapping helper: filters `< 10` turn threshold, maps `messageIndex` -> normalized vertical rail position `[0f, 1f]`, generates short preview label safely for empty/tool-only turns, and flags starred turns when `K3` IDs are provided.
  - Drag fraction -> target `LazyColumn` index clamping (`0..lastIndex`).

---

### Phase 3: Rich Output & Single-Message Sharing

*Scope:* Zero new permissions, `play` + `foss`, independently shippable.  
*Entry Gate:* Phase 2 complete and green.  
*Exit Gate:* Full Verification Gate passes with 0 failures and 0 lint errors; verify `THIRD_PARTY_NOTICES.md` includes Mermaid's MIT license.

#### Lane `K5`: Mermaid Diagrams (+ PNG Export) & Sandboxed HTML Artifact Preview

*Priority:* P0 (agents emit Mermaid architecture/sequence diagrams and HTML snippets constantly)  
*Goal:* Render `mermaid` code fences natively inside chat (with Code toggle + PNG export) and offer an explicit **Preview** button on `html` code fences inside a locked-down offline `WebView`.

- **Owned Files:**
  - `gradle/libs.versions.toml` + `app/build.gradle.kts` (`androidx-webkit = 1.18.0`, already cached locally with zero uncached transitive deps)
  - New: `app/src/main/assets/mermaid/` *(vendored pinned MIT `mermaid.min.js` 11.x verified via SHA-256 + minimal wrapper HTML template)*
  - New: `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/SandboxedRichPreview.kt` *(reusable Mermaid renderer + `SandboxedPreviewSecurity` + HTML preview dialog + PNG export)*
  - New or extracted: `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/MediaSaveHelper.kt` *(byte-level PNG save to MediaStore `Pictures/Hylo` + `FileProvider` share, extracted from `GatewayMediaLoader.kt` and reused by `K6`)*
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/MarkdownContent.kt` *(wire `mermaid` and `html`/`htm` fenced code blocks + streaming-aware `hasUnclosedFencedCodeBlock` check)*
  - `THIRD_PARTY_NOTICES.md` *(add Mermaid MIT license text)*
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/host/AboutHyloSubScreen.kt` *(mirror Mermaid MIT license in `HYLO_OPEN_SOURCE_NOTICES` + `HYLO_FULL_LICENSE_TEXTS`)*
- **Concrete Security & Asset Specification:**
  - `SandboxedPreviewSecurity`: serves local assets via `WebViewAssetLoader` restricted to `https://appassets.androidplatform.net/assets/mermaid/`; `shouldInterceptRequest` returns an empty `403` `WebResourceResponse` for everything except `about:blank`, `data:`, and allowed mermaid asset URLs; `shouldOverrideUrlLoading` always returns `true`.
  - Strict CSP `<meta>` tag: `default-src 'none'; script-src 'unsafe-inline' https://appassets.androidplatform.net; style-src 'unsafe-inline'; img-src data:;`.
  - Inject Mermaid source via Base64 + `TextDecoder` so literal `</script>` inside a diagram cannot break out of the HTML wrapper template.
  - Disable `allowFileAccess`, `allowContentAccess`, `allowFileAccessFromFileURLs`, `allowUniversalAccessFromFileURLs`, `domStorageEnabled`, `databaseEnabled`, and geolocation; attach zero `addJavascriptInterface` bridges.
  - Rasterize inline Mermaid previews into an LRU `Bitmap` cache so `LazyColumn` does not retain dozens of live `WebView` instances.
- **Binding Decisions & Requirements:**
  1. **Zero-network, strictly sandboxed `WebView`:**
     - `javaScriptEnabled = true` (required for Mermaid/HTML preview), **all** file/content/universal access disabled: `allowFileAccess = false`, `allowContentAccess = false`, `allowFileAccessFromFileURLs = false`, `allowUniversalAccessFromFileURLs = false`, `domStorageEnabled = false`, `databaseEnabled = false`.
     - Override `WebViewClient.shouldInterceptRequest` to **block every external request** (allow only `about:blank`, `data:`, or the exact in-memory/asset origin for `mermaid.min.js`), returning an empty `403` `WebResourceResponse` for anything else.
     - Override `shouldOverrideUrlLoading` to return `true` (never navigate inside the preview `WebView`).
     - Include a strict Content-Security-Policy meta tag (`default-src 'none'; script-src 'unsafe-inline' https://appassets.androidplatform.net; style-src 'unsafe-inline'; img-src data:;`) using `WebViewAssetLoader` for local asset serving (avoids `file://` origin quirks).
     - Remove `searchBoxJavaBridge_` / no `addJavascriptInterface` with privileged native bridges (for Mermaid SVG/PNG capture, use `evaluateJavascript` or `View.draw(Canvas)` — zero arbitrary JS->Kotlin file/network calls).
  2. **Offline bundled Mermaid:** Bundle a pinned, minified `mermaid.min.js` in `app/src/main/assets/mermaid/` (no CDN). Record version + MIT license in `THIRD_PARTY_NOTICES.md`.
  3. **Mermaid UX:**
     - Render inline only after the closing fence arrives (do **not** thrash WebView re-renders on every streaming delta). While streaming, show the normal syntax-highlighted code block with a quiet `"Diagram renders when complete"` badge.
     - Provide a segmented **Diagram / Code** toggle, **Expand** fullscreen zoomable view, **Save PNG** (to MediaStore `Pictures/Hylo`), and **Share PNG** (via `FileProvider`).
     - Theme Mermaid (`dark` vs `default`/light) from `HyloExpressiveTheme` surface colors so diagrams never flash white in dark/AMOLED themes.
     - On Mermaid syntax/parse failure, fall back cleanly to the code block with a subtle 1-line error note.
  4. **HTML preview UX:**
     - Keep `html` / `htm` code blocks showing **Code** by default (never auto-execute untrusted HTML in the scrolling chat timeline).
     - Add an explicit **Preview** pill in the code block header that opens a fullscreen sandboxed modal dialog with a clear `"Offline preview"` badge and **Close** button.
  5. **Performance guard:** Avoid keeping dozens of live `WebView` instances inside `LazyColumn`. Render Mermaid previews into a cached `Bitmap` once ready (or cap live inline WebViews and swap to the rasterized `Bitmap` thumbnail while preserving fullscreen **Expand** for crisp pinch-zoom).
- **Required Tests:**
  - `MarkdownContent` fence classification: `mermaid` (complete vs streaming), `html` / `htm`, and normal code languages.
  - Security helper tests: `WebView` request allowlist blocks `http://`, `https://` (non-asset host), `file://`, and `content://`; allows only `https://appassets.androidplatform.net/assets/mermaid/...` and `data:`.
  - HTML/Mermaid payload escaping helper tests (closing `</script>` inside a diagram or code snippet cannot break out of the wrapper template).

---

#### Lane `K6`: Single-Message Export (Markdown, Plain Text, Rendered Share Card Image)

*Priority:* P1 (pairs cleanly with `K3` starred replies and `K5` PNG export)  
*Goal:* Export or share a single message (or copied selection) as Markdown, clean plain text, or a themed shareable image card without exporting the whole conversation.

- **Owned Files:**
  - New: `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/MessageExportSheet.kt`
  - New: `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/MessagePlainTextFormatter.kt` *(preserves fenced code block contents & inline code; Android ICU escaped `\}` regexes; leaves `SpeechMarkdownSanitizer.kt` untouched)*
  - New: `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/MessageShareCardRenderer.kt` *(pure-Android `Canvas`/`StaticLayout` bitmap renderer)*
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/ChatThreadScreen.kt` *(per-message Export action button on assistant & user action bars)*
  - `app/src/main/kotlin/app/pixelmark/hylo/ui/chat/MediaSaveHelper.kt` *(shared MediaStore `Pictures/Hylo` save + `FileProvider` `shared_media/` PNG share)*
- **Concrete Sizing & Lifecycle Specification:**
  - Share card dimensions: fixed `1080px` width, height dynamically computed up to `4096px` max. Oversized messages truncate cleanly with a `"Continued in chat"` footer note and return `wasTruncated = true` so `MessageExportSheet` surfaces a 1-line hint suggesting **Markdown** export.
  - Temporary `Bitmap` instances are recycled safely when the sheet dismisses or after PNG compression finishes.
- **Binding Decisions & Requirements:**
  1. **Keep existing full-chat export:** Leave the top-bar overflow **Export Markdown** (whole session) untouched.
  2. **Per-message Export sheet:** Add **Export** to each assistant/user message overflow or action bar, opening a compact M3E bottom sheet with 3 clear choices:
     - **Markdown** (`Intent.ACTION_SEND` `text/plain` with raw message Markdown + optional Copy).
     - **Plain text** (strips Markdown formatting cleanly while preserving code blocks and readable links — distinct from `SpeechMarkdownSanitizer` which drops code blocks for TTS).
     - **Image card** (renders a crisp, themed PNG card with `HyloExpressiveTheme` colors, agent name/model subtle footer, generous padding, and live thumbnail preview inside the sheet) with **Save** (`Pictures/Hylo`) and **Share** (`FileProvider` `image/png`).
  3. **Memory-safe image bounds:** Enforce a safe maximum bitmap height/width (e.g., width `1080px`, max height `4096px`). If a reply is too tall to fit cleanly on one card, truncate gracefully with a visible `"Continued in chat"` footer note and surface a clear 1-line hint suggesting **Markdown** export for the full text.
  4. **Recycle/release safely:** Recycle temporary `Bitmap` instances when the sheet dismisses or after PNG compression finishes.
- **Required Tests:**
  - Plain-text formatter: strips heading/bold/italic/link syntax while preserving fenced code block contents and inline code.
  - Share card sizing calculator: enforces `1080px` width, respects `4096px` max height cap, flags truncation cleanly for huge messages.
  - Export sheet callback wiring for Markdown, plain text, Save image, and Share image.

---

## 4. Handoff Protocol for Antigravity (`agy`)

1. Start by checking `git status`, `git log -n 5 --oneline`, and `free -h` in `/var/home/jason/projects/Hylo`.
2. Execute **one lane at a time** in order: `K1` -> `K2` -> `K3` -> `K4` -> `K5` -> `K6`.
3. For each lane:
   - Run targeted red-check test(s) first where practical.
   - Implement the minimal complete change matching Hylo's existing conventions (Compose M3E, dedicated DataStores, backward-compatible `internal constructor`s, both `StudioDeckShell` call sites + `HyloBubbleChatActivity` awareness).
   - Run targeted unit tests for the touched modules, then the Full Verification Gate at the end of each phase.
   - Commit cleanly (`feat(hylo): K<N> <short title>`) before starting the next lane.
4. Update `CHANGELOG.md` and `README.md` only at the final release gate after all selected phases are green.
5. Do not push or touch physical Android devices without explicit approval.
