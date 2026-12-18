# Hermes Gateway Plugin Spec: `hylo-browser`

Status: **Hylo client support implemented; awaiting companion `~/.hermes/plugins/hylo-browser/` implementation in Hermes Agent.**

This specification defines the standalone Hermes Agent plugin **`hylo-browser`** so Hermes can provide **Live Browser Control (`browser_stream_v1`)**, **Interactive Browser Handoff (`browser.handoff`)**, and **Show-Once Workflow Capture (`browser_record_v1` / "Teach Routine")** to Hylo **without patching or forking core `hermes-agent`** (surviving `hermes update` cleanly).

Hylo automatically probes canonical `/api/browser/*` first and falls back transparently to `/api/plugins/hylo-browser/*` on HTTP `404`, `405`, or `501`.

---

## 1. Plugin Package Layout & Activation

Install under `~/.hermes/plugins/hylo-browser/`:

```text
~/.hermes/plugins/hylo-browser/
├── plugin.yaml
├── __init__.py
└── dashboard/
    ├── manifest.json
    ├── plugin_api.py
    └── dist/
        └── index.js          # empty stub module (optional; avoids SPA loader 404s if probed)
```

### `plugin.yaml`

```yaml
manifest_version: 2
name: hylo-browser
version: "1.0.0"
description: >-
  CDP live browser screencast streaming, interactive input relay, semantic DOM/AX
  workflow recording, and SKILL.md synthesis endpoints for Hylo (/api/plugins/hylo-browser/*).
author: Hylo / Hermes
requires_hermes: ">=0.22.5"
```

### `dashboard/manifest.json`

```json
{
  "name": "hylo-browser",
  "label": "Hylo Browser",
  "description": "Live CDP browser streaming and workflow recording bridge for Hylo.",
  "icon": "Globe",
  "version": "1.0.0",
  "tab": { "path": "/hylo-browser", "hidden": true },
  "entry": "dist/index.js",
  "api": "plugin_api.py"
}
```

### Activation & Isolation Constraint

- Hermes mounts `dashboard/plugin_api.py`'s `router` (`APIRouter`) automatically under `/api/plugins/hylo-browser/` when enabled:
  ```bash
  hermes plugins enable hylo-browser
  ```
- Restart the Hermes web/gateway process after enabling.
- **Important (`plugins.isolation`):** Plugin WebSockets (`@router.websocket`) run in-process only. Leave `plugins.isolation` at the default (`in_process`), because `plugins.isolation: host` does not forward plugin WebSockets yet (`hermes_cli/web_server_dashboard.py`, `_mount_hosted_plugin_api`).

---

## 2. Critical Hermes Query-Param Rule (`target_profile`, NEVER `?profile=`)

In `hermes_cli/web_server_dashboard.py`, every plugin route under `/api/plugins/<name>/*` is wrapped with `Depends(_plugin_route_secret_scope)`, where FastAPI binds any query parameter literally named `profile`. Sending `?profile=all` causes Hermes's core `_resolve_profile_dir("all")` to fail **before plugin handlers run** with HTTP `404: "Profile 'all' does not exist."` (and secondary profiles can be refused by `in_process_router_refused`).

Therefore:
- `/api/plugins/hylo-browser/*` **MUST NOT** require `?profile=` in query strings.
- Read the requested profile from **`?target_profile=<name|all>`** on `GET /sessions`, `POST /sessions/{id}/close`, and `WS /stream/{id}`, and from JSON **`body.profile`** on `POST /sessions` and `POST /recordings/{id}/synthesize`.
- Resolve profile homes internally inside the plugin (e.g. `hermes_cli.profiles`) and validate profile names strictly (`^[A-Za-z0-9._-]{1,64}$` or `"all"`, rejecting `"."`, `".."`, slashes, etc.).

---

## 3. REST Contract (`/api/plugins/hylo-browser/*`)

Hermes's dashboard HTTP auth middleware enforces auth automatically on `/api/plugins/hylo-browser/*`.

### 3.1 `GET /api/plugins/hylo-browser/sessions`
- **Query param:** `target_profile: str = "all"` (`"all"`, omitted/`""` for launch/all accessible profiles, or a specific profile name).
- **Response (`200 OK`):**
  ```json
  {
    "sessions": [
      {
        "session_id": "profile-default",
        "profile": "default",
        "url": "https://portal.example.com/reports",
        "title": "Reports",
        "viewport_width": 1280,
        "viewport_height": 800,
        "status": "active",
        "idle_s": 4.2,
        "handoff_pending": false
      }
    ]
  }
  ```

### 3.2 `POST /api/plugins/hylo-browser/sessions`
- Launches (or attaches cleanly to) an interactive headless/CDP Chromium browser session for Teach Routine or live browsing, navigating to `url` if provided.
- **Request body:**
  ```json
  {
    "profile": "ops",
    "url": "https://billing.acme.com/export",
    "goal": "Download weekly billing CSV"
  }
  ```
- **Security rules:**
  - Validate `url` if provided: only allow `http://` or `https://` URLs; block `file://`, `javascript:`, `chrome://`, internal cloud metadata IPs (`169.254.169.254`), and loopback self-gateway URLs unless explicitly permitted.
  - Isolate each session per profile user-data-dir so cookies/storage never cross profile boundaries.
- **Response (`200 OK`):** Single `BrowserSessionDescriptor` JSON object matching section 3.1.

### 3.3 `POST /api/plugins/hylo-browser/sessions/{session_id}/close`
- **Path validation:** Validate `session_id` matches `^[A-Za-z0-9._-]{1,128}$` (reject `.`, `..`, `/`, `\`).
- **Query param:** `target_profile: Optional[str] = None`.
- Closes the named browser session/supervisor cleanly (and cancels any active recording buffer for it).
- **Response (`200 OK`):** `{ "ok": true, "message": "closed" }`

### 3.4 `POST /api/plugins/hylo-browser/recordings/{recording_id}/synthesize`
- Synthesizes an editable `SKILL.md` + suggested routine parameters from captured semantic steps (and any server-side recording buffer for `recording_id`).
- **Path validation:** Validate `recording_id` matches `^[A-Za-z0-9._-]{1,128}$` (reject `.`, `..`).
- **Request body:**
  ```json
  {
    "profile": "ops",
    "title_hint": "Download weekly billing CSV",
    "goal_hint": "Download weekly billing CSV",
    "steps": [
      {
        "step_index": 1,
        "action": "fill",
        "url_pattern": "https://billing.acme.com/login",
        "role": "textbox",
        "accessible_name": "Password",
        "visible_text": "",
        "css_selector": "#password",
        "test_id": "login-password",
        "value_preview": null,
        "redacted_placeholder": "{{vault:billing.acme.com}}",
        "redacted": true,
        "input_type": "password",
        "autocomplete": "current-password",
        "timestamp_ms": 1797542000123
      }
    ]
  }
  ```
- **Response (`200 OK`):**
  ```json
  {
    "recording_id": "rec_abc123",
    "skill_name": "download-weekly-billing-csv",
    "skill_category": "browser",
    "skill_markdown": "---\nname: download-weekly-billing-csv\n...\n",
    "suggested_routine_name": "Download weekly billing CSV",
    "suggested_schedule": "every 1 day",
    "suggested_prompt": "Run the `download-weekly-billing-csv` skill and summarize the outcome.",
    "steps": [],
    "placeholders": ["{{vault:billing.acme.com}}"],
    "warnings": []
  }
  ```
- **Important guardrail:** Must **NOT** auto-save the skill or create any cron job. Hylo displays `DraftSkillReviewSheet` for explicit user confirmation first.

---

## 4. WebSocket Contract (`/api/plugins/hylo-browser/stream/{session_id}`)

- **Route:** `@router.websocket("/stream/{session_id}")`
- **Optional query param:** `?target_profile=<name>` (do NOT pass `?profile=`).
- **Validate `session_id`:** Reject empty, `.`, `..`, slashes, or control characters.

### 4.1 Exact WebSocket Authentication (CRITICAL)

Hylo opens this socket by minting a single-use ticket via `POST /api/auth/ws-ticket` and sending:
- Header: `Sec-WebSocket-Protocol: hermes-gateway-v1, hermes-gateway-ticket.<ticket>`
- (Plus any configured custom auth headers; **zero credentials in query string**.)

Hermes's `PluginApiWebSocketGate` validates `Origin`/`Host` (`_ws_request_is_allowed`) automatically, **and the plugin `@router.websocket` handler MUST verify auth fail-closed** before doing any browser work:

```python
from hermes_cli.web_server_chat import _ws_request_is_allowed, _ws_auth_ok, _consume_ws_ticket, _ignore_rejection

allowed = _ws_request_is_allowed(ws)
authed = _ws_auth_ok(ws) if allowed else False
if allowed and not authed:
    # Support non-webapp loopback mode where _ws_auth_ok does not inspect ?ticket=/gateway subprotocol
    consumed = _consume_ws_ticket(ws, _ignore_rejection)
    authed = consumed is not None and consumed[0] is None

if not (allowed and authed):
    await ws.close(code=4401)
    return

subprotocol = getattr(ws, "_hermes_ws_subprotocol", None)
await ws.accept(subprotocol=subprotocol)
```

Accepting with `subprotocol=getattr(ws, "_hermes_ws_subprotocol", None)` reflects `"hermes-gateway-v1"` (never echoing the ticket token) whenever `hermes-gateway-ticket.<ticket>` was presented.

### 4.2 Server -> Client Frames

1. **Binary screencast frame (CDP `Page.startScreencast`):**
   - Header byte `0x01` + **4-byte big-endian unsigned integer `frame_id`** + raw JPEG/WebP bytes.
   - Apply network backpressure: wait for `{"type":"ack","frame_id":<int>}` (with a sensible recovery timeout) before pushing unbounded frames.
   - Do **not** write screencast frames to disk.

2. **Metadata text JSON frame (`"type": "meta"`):**
   ```json
   {
     "type": "meta",
     "url": "https://app.example.com/reports",
     "title": "Reports",
     "is_secure": true,
     "viewport_w": 1280,
     "viewport_h": 800,
     "can_go_back": false,
     "can_go_forward": false,
     "focused_input_type": "text|password|email|number|none",
     "controlled_by_other": false,
     "record_supported": true,
     "recording_id": "rec_abc123",
     "recording_active": false,
     "recording_paused": false,
     "recording_step_count": 0,
     "error": null
   }
   ```
   Set `"record_supported": true` when `browser_record_v1` step recording is enabled.

3. **Recording state JSON frame (`"type": "record_state"`):**
   ```json
   {
     "type": "record_state",
     "recording_id": "rec_abc123",
     "enabled": true,
     "paused": false,
     "step_count": 3,
     "redacted_count": 1,
     "supported": true,
     "error": null
   }
   ```

4. **Captured semantic step JSON frame (`"type": "record_step"`):**
   Emit each user action captured via CDP (`DOM.getNodeForLocation`, `DOM.describeNode`, `Accessibility.getPartialAXTree`, URL change listener, etc.):
   ```json
   {
     "type": "record_step",
     "recording_id": "rec_abc123",
     "step": {
       "step_index": 1,
       "action": "click|fill|select|navigate|press_key",
       "url_pattern": "https://app.example.com/login",
       "role": "textbox",
       "accessible_name": "Password",
       "visible_text": "",
       "css_selector": "#password",
       "test_id": "password-input",
       "value_preview": null,
       "redacted_placeholder": "{{vault:app.example.com}}",
       "redacted": true,
       "input_type": "password",
       "autocomplete": "current-password",
       "timestamp_ms": 1797542000123
     }
   }
   ```

5. **Error text JSON frame (`"type": "error"`):**
   ```json
   { "type": "error", "message": "Human-readable description" }
   ```

### 4.3 Client -> Server Messages

| Message | Semantics |
|---|---|
| `{"type":"ack","frame_id":42}` | Acknowledge screencast frame (`Page.screencastFrameAck`) |
| `{"type":"tap","x_norm":0.5,"y_norm":0.25,"button":"left","click_count":1}` | Map `[0.0..1.0]` to CSS viewport pixels -> `Input.dispatchMouseEvent` |
| `{"type":"scroll","x_norm":0.5,"y_norm":0.5,"delta_x":0,"delta_y":120}` | `Input.dispatchMouseEvent(type="mouseWheel")` |
| `{"type":"text","value":"..."}` | `Input.insertText` — **NEVER log `value`** server-side or into recorded steps if sensitive |
| `{"type":"key","key":"Enter"}` | `Enter \| Tab \| Backspace \| Escape \| ArrowUp \| ArrowDown` -> `Input.dispatchKeyEvent` |
| `{"type":"nav","action":"back\|forward\|reload"}` | Browser history / page reload (no arbitrary URL navigation inside handoff mode) |
| `{"type":"viewport","width":390,"height":844,"mobile":true}` | `Emulation.setDeviceMetricsOverride` |
| `{"type":"mode","interactive":true}` | Watch vs. active control lock (`controlled_by_other: true` if another controller holds the lock) |
| `{"type":"record","enabled":true,"paused":false,"recording_id":null}` | Start/pause/resume/stop semantic recording on this session |

---

## 5. Server-Side Fail-Closed Redaction Rules (Mandatory)

Even though Hylo enforces client-side redaction (`BrowserRecordRedactor`), the plugin **MUST** scrub secrets fail-closed before holding steps in memory or emitting `record_step` / synthesizing `SKILL.md`:

- **Always redact when any of the following matches:**
  - `input_type == "password"`
  - `autocomplete` in `{"current-password", "new-password", "one-time-code", "cc-number", "cc-csc", "cc-exp", "cc-exp-month", "cc-exp-year"}`
  - Accessible label / name / selector hints contain OTP/2FA keywords (`otp`, `2fa`, `totp`, `one-time`, `verification code`, `security code`, `authenticator`, `mfa`) -> placeholder `{{ask_user:totp}}`
  - Accessible label / name / selector hints contain secret/payment keywords (`password`, `passcode`, `pin`, `secret`, `token`, `api_key`, `cvv`, `cvc`, `ssn`, `card number`, etc.) -> placeholder `{{vault:<origin_host>}}` (or `{{ask_user:payment_verification}}` / `{{ask_user:<field>}}`)
  - Raw value matches known secret patterns (`sk-*`, `ghp_*`, `glpat-*`, `xoxb-*`, `AIza*`, JWT `eyJ...`, `Bearer ...`, PEM blocks, long high-entropy tokens, credit-card Luhn numbers)
- **Discard plaintext immediately:** Set `value_preview = None`, `redacted = True`, `redacted_placeholder = "{{...}}"`, and never write raw `text` input frames to disk or logs.
- Strip URL query secrets (`token`, `code`, `secret`, `key`, `password`, `auth`, `sig`, etc.) from `url_pattern`.

---

## 6. Optional Core Integration: `browser.handoff` & Agent Tools

In `in_process` mode, `hylo-browser/__init__.py` can also expose:
- **`browser_request_handoff` agent tool (optional):** Calls `tui_gateway.server_requests.send(...)` with method `"browser.handoff"` and params:
  ```json
  {
    "session_id": "<gateway session_id>",
    "browser_session_id": "<session_id>",
    "profile": "<profile>",
    "reason": "SSO sign-in / 2FA required",
    "category": "auth",
    "url": "https://portal.example.com/login",
    "origin": "https://portal.example.com",
    "viewport_width": 1280,
    "viewport_height": 800,
    "expires_at_epoch_s": 1797542300
  }
  ```
  Wait for Hylo's JSON-RPC resolution `{ "outcome": "completed" | "cancelled" | "timed_out" }`, notifying the calling agent turn when the user taps **Hand Back to Bot** or **Cancel Handoff**.

*(Note on `runtime.describe.capabilities`: Hermes plugins do not currently mutate core `runtime.describe.capabilities`, which is why Hylo probes `/api/browser/*` -> `/api/plugins/hylo-browser/*` directly.)*
