# Privacy Policy for Hylo

*Effective Date: 2026-12-22*  
*Application ID: `app.pixelmark.hylo`*

Hylo is an open-source native Android client for self-hosted and cloud **Hermes Agent** gateways. Your conversations, credentials, and host configurations belong strictly to you.

---

## 1. Zero Third-Party Tracking or Telemetry

- Hylo contains **no analytics SDKs, no advertising SDKs, no crash-reporting trackers, and no third-party data brokers**.
- Hylo never collects, sells, rents, or shares your personal data, chat messages, prompts, files, or host URLs with the app author or any third party.

---

## 2. Data Stored Locally on Your Device

Hylo stores the following data solely on your Android device to operate the app:

- **Encrypted Credentials:** Gateway bearer tokens, OAuth refresh tokens, and Nous Portal tokens are encrypted at rest inside the Android Keystore via AES-GCM.
- **Local Cache (Room Database):** Paired gateway host metadata, agent profiles, synced conversation summaries/messages, pinned Living Board snapshots, and pending outbox items.
- **App Preferences, Drafts, Templates, Quick Phrases & Favorites (DataStore):** Theme/palette, reading typography settings, voice/TTS options, notification preferences, UI options, persisted per-chat drafts (dedicated `hylo_chat_drafts` store, max 50 entries / 16 KB UTF-8 each), saved manual routine templates (dedicated `hylo_routine_templates` store, max 50 entries), quick phrases and single-turn instruction cards (dedicated `hylo_quick_phrases` store, max 30 entries / 2 KB UTF-8 each), and starred message favorites (dedicated `hylo_message_favorites` store, max 200 entries / 16 KB UTF-8 each, purged when a host is removed).
- **Cloud Backup Excluded:** Android Auto Backup and device-to-device transfers are explicitly disabled (`android:allowBackup="false"`, `data_extraction_rules.xml`, and `full_backup_content.xml`) so local databases, preferences, and tokens are never uploaded to cloud backup services.

---

## 3. Network Communications You Initiate

Hylo connects only to endpoints you configure or opt into:

1. **Your Paired Hermes Gateway (`hermes webapp` / `hermes gateway`):**
   - Sends prompts, session operations, configuration edits, workspace file operations, and receives responses over HTTPS/WSS.
   - Public non-HTTPS endpoints are rejected (`fail-closed`). HTTP/WS is permitted only when you explicitly opt in for a private LAN, loopback, or Tailscale IP address.
2. **Nous Portal (`portal.nousresearch.com`, Optional):**
   - Contacted only if you explicitly choose **"Sign in with Nous Portal"** during onboarding or host management to authenticate via OAuth and discover your Hermes Cloud agents.
3. **Link Previews (Optional):**
   - When **"Link previews in chat"** is enabled in settings, Hylo fetches public HTTPS page metadata (title/description/Open Graph tags) directly for HTTPS URLs shared in chat. You can disable this toggle at any time.
4. **GenUI & Chat Inline Images (Public HTTPS):**
   - Living Boards (GenUI blocks) and Markdown replies may reference public HTTPS image URLs. When rendered, Hylo fetches those images directly from their public HTTPS hosts through the hardened Coil/OkHttp pipeline. A public-address guard blocks loopback, private, link-local, and Tailscale targets, and size/time caps apply. These requests go straight to the image host selected by your agent or message and are never routed through the Hylo developer.

---

## 4. Permissions Explained

| Android Permission | Why Hylo Requests It |
| :--- | :--- |
| `INTERNET` | Connects to your configured Hermes Gateway, optional Nous Portal authentication, and optional HTTPS link previews. |
| `POST_NOTIFICATIONS` *(Runtime, Android 13+)* | Displays streaming reply updates, tool/action approval alerts, and routine delivery notifications according to your notification settings. |
| `POST_PROMOTED_NOTIFICATIONS` *(Android 16+)* | Supports Android 16 promoted Live Updates progress notifications during active agent turns when permitted by the system. |
| `RECORD_AUDIO` *(Runtime, optional)* | Requested strictly when you tap or hold the microphone button to dictate a message via Android's `SpeechRecognizer`. Audio is routed directly to the device's configured speech recognition service (never recorded in the background, never stored by Hylo, and never sent to the Hylo developer). |
| `FOREGROUND_SERVICE` & `FOREGROUND_SERVICE_REMOTE_MESSAGING` *(**`foss`** flavor only)* | Powers the strictly **opt-in** *"Keep teammate alerts live"* toggle so Hylo can maintain a persistent WebSocket to your Hermes Gateway for timely approvals and alerts. Disabled by default. The **`play`** flavor does **not** declare or request `FOREGROUND_SERVICE_REMOTE_MESSAGING` and omits the indefinite keep-alive toggle; Play builds rely on WorkManager periodic sync and the WebSocket while Hylo is in the foreground. |

Hylo does **not** request location, contacts, calendar, call logs, SMS, or camera permissions in either the `play` or `foss` flavors. Microphone access (`RECORD_AUDIO`) is strictly optional and user-initiated for voice dictation.

### Build Flavor Behavior (`play` vs `foss`)

- **`play` flavor (Google Play submission):** `ENABLE_KEEP_ALIVE_FGS=false`, no `FOREGROUND_SERVICE_REMOTE_MESSAGING` permission or remote-messaging foreground service in the merged manifest; notifications and routine refreshes use WorkManager periodic sync and foreground WebSocket connections.
- **`foss` flavor (direct open-source distribution):** retains the opt-in *"Keep teammate alerts live"* foreground service (`FOREGROUND_SERVICE_REMOTE_MESSAGING`) and its persistent WebSocket behavior, disabled by default and stoppable from the ongoing notification or settings toggle.

---

## 5. Data Retention & Deletion

- **On Your Device:** You can remove a paired gateway host at any time from **Host > Ops > Manage Hosts**, clear Hylo's storage in Android System Settings, or uninstall Hylo to delete all locally cached sessions, preferences, and Keystore credentials immediately.
- **On Your Servers:** Conversation transcripts, agent profiles, and workspace files live on the Hermes Gateway or Nous Portal account you choose to connect to and are governed by your own server administration or Nous Portal's terms.

---

## 6. Children's Privacy

Hylo is a developer and productivity client and is not directed to children under 13 (or the minimum age required in your jurisdiction).

---

## 7. Contact & Support

For privacy questions, security reports, or support:
- **Repository & Issue Tracker:** [https://github.com/jcrabapple/hylo/issues](https://github.com/jcrabapple/hylo/issues)
- **License:** MIT License (`LICENSE`)
