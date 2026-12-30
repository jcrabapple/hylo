# Hylo Offline Demo Mode Creative Direction and Copy Gate

**Authority:** `DIRECTION-offline-demo-mode` governs experience shape, visible copy, and seeded prose for `docs/plans/PLAN-offline-demo-mode.md` (`D1` through `D6`).
**Inherits:** `DIRECTION-wave1-m3e.md` (**Atelier Switchboard**), `DIRECTION-wave2-chat.md` (**Editorial Transcript and Console Dock**), and `DIRECTION-phase5-living-boards.md` (**Magnetic Desk Blotters**).
**Scope:** First-run demo entry, persistent demo status and exit, simulated-action feedback, four teammates, five chats, one GenUI Living Board, streaming replies, routines, Kanban, Unified Inbox, and Play reviewer instructions.
**Locked protocol values:** Machine `__hylo_demo__`, profiles `default` / `research` / `ops` / `design`, GenUI block `d0000001`, five session IDs from the plan, and Play copy at most 500 characters.

---

**Reading the brief:** Give a Play reviewer a truthful, fully explorable offline workspace in one tap, while making the simulated state impossible to mistake for a real gateway or a real host mutation.

---

## Directions

### 1. Release Desk (Recommended)

- **One-line pitch:** Seed one coherent release-readiness workday, then let every hub show a different operational view of the same canary, checks, documents, artifacts, and review tasks.
- **How it works:** A bottom-anchored `Try demo` action stays visible below the real connection flows. Inside, one calm status strip identifies the sandbox and carries `Exit demo`. Mara coordinates, Theo researches, Priya runs operations, and June handles design review. The flagship chat leads to a native board whose metrics reappear in routines, Kanban, and Inbox.
- **Precedent:** **Stripe test mode** for an explicit sandbox boundary and harmless mutations, plus **Material Components Catalog** for deterministic fixtures that exercise real components instead of static screenshots.
- **Risk:** A scripted scenario can feel like a guided advertisement. Avoid that by making the content operationally specific, keeping every control interactive, and never forcing a tour order.
- **Buildable first step:** Add the two shared chrome elements and seed the flagship session plus `d0000001`; the remaining fixtures reuse the same release facts.

### 2. Reviewer's Map

- **One-line pitch:** Add a optional checklist that deep-links reviewers through Chat, Agents, Routines, Inbox, and Host.
- **How it works:** A compact sheet tracks six review stops and opens the relevant seeded surface at each step.
- **Precedent:** **Google Codelabs** task checklists.
- **Risk:** It adds tour chrome, competes with the actual product, and makes reviewers inspect a checklist instead of Hylo. It also expands implementation scope without improving the core sandbox.

### 3. Specimen Shelf

- **One-line pitch:** Present isolated feature specimens with short captions rather than one connected workspace.
- **How it works:** Each hub receives independent examples chosen only to exercise rendering states.
- **Precedent:** **Android Material Components Catalog** component demos.
- **Risk:** It proves rendering but not product coherence. Independent fake names, metrics, and jobs make Hylo feel like a component gallery rather than an operational control plane.

---

## The safe one I'm refusing

**Generic Sample Admin:** bury a text link below the gateway form, paste placeholder Latin into chat bubbles, invent a few people with fake email addresses, paint a red `OFFLINE` bar across every screen, and return `Success` for every mutation. That is easy to seed and impossible to trust. It hides the reviewer entry, misrepresents host effects, and throws away Hylo's editorial transcript and multi-agent identity.

---

## Pick: Release Desk

**Reason:** It gives reviewers a fast path through the real product with no mandatory tour, no network dependency, and no ambiguity about what is simulated. One connected dataset makes the app feel inhabited while the shared status strip and explicit exit copy protect real users.

---

# Binding experience and copy contract

## `DM-D1`: Voice, fixture, and accessibility invariants

1. **Voice:** Write like a competent release team leaving useful notes. Lead with the outcome, name evidence, and keep open work explicit. No hype, exclamation marks, apology loops, motivational copy, faux intimacy, or claims that a live model or host did something.
2. **Language:** US English. No em dashes, placeholder Latin, fake personal email addresses, fake personal handles, real credentials, or real-looking secret values. Profile slugs such as `@ops` are system identifiers, not personal handles.
3. **Offline honesty:** Seeded content is fictional and local. Any text that describes a fresh demo-generated answer must identify it as simulated. Historical seeded transcripts do not need a disclaimer on every paragraph because the persistent indicator supplies the boundary.
4. **No remote content:** Do not seed external image, link-preview, email, social, repository, or documentation URLs. Local citations use workspace paths. Artifact opens resolve against the in-memory workspace only.
5. **Freshness:** Derive timestamps from demo entry time using the offsets in this document. Do not hardcode a calendar date that makes the roster look stale.
6. **Touch and semantics:** Every interactive control has a minimum `48dp` by `48dp` touch envelope and an explicit accessible name. Icon-only controls also have content descriptions. Status is never conveyed by color alone.
7. **Theme and motion:** Use `MaterialTheme.colorScheme` roles in light, dark, and AMOLED themes. No hardcoded red, amber, or green demo badge. Decorative motion is unnecessary; streaming uses the existing calmer-motion-aware indicators.
8. **Compact layouts:** Verify `320dp` and `390dp` widths, portrait and landscape, large text, empty and dense states. Fixed demo chrome must participate in layout insets rather than cover fields, lists, composers, or navigation.
9. **Copy punctuation:** The middle dot in `Demo mode · Offline` is intentional. Ellipses belong only in `Opening demo...`; do not substitute a Unicode ellipsis.

### Locked visible labels

| Surface | Exact label |
| :--- | :--- |
| First-run demo action | `Try demo` |
| Demo action busy state | `Opening demo...` |
| Persistent status | `Demo mode · Offline` |
| Persistent exit action | `Exit demo` |
| Exit dialog cancel | `Keep demo` |
| Exit dialog confirmation | `Exit demo` |

Do not rename these labels in code, tests, Play instructions, screenshots, or accessibility text.

---

## `DM-D2`: First-run onboarding entry

### Placement and hierarchy

1. Add a compact `Scaffold.bottomBar` demo dock only when `onNavigateBack == null`. It is visually and spatially below the hero, Nous Portal, and gateway form while remaining visible on the initial viewport without scrolling.
2. Keep the existing connection hierarchy:
   - `Check host`: filled primary button.
   - `Sign in with Nous Portal`: filled tonal button.
   - `Try demo`: outlined tertiary button.
3. The dock is not another hero card. Use a flat `Surface` in `surface`, a `1dp` top divider in `outlineVariant`, `16dp` horizontal padding, `12dp` top padding, and navigation-bar-aware bottom padding. Do not add an icon, illustration, gradient, shadow, or promotional heading.
4. Dock contents, in order:
   - Supporting microcopy, centered, `bodySmall`, `onSurfaceVariant`, maximum two lines at default font scale.
   - `8dp` gap.
   - Full-width `OutlinedButton`, `HyloShapeTokens.Full`, minimum `48dp` height.
5. The scrollable onboarding content consumes the scaffold's bottom-bar inset. The dock follows IME insets and never covers the gateway URL field, provider controls, Privacy Policy action, or error cards. At large text sizes the microcopy wraps and the gateway content scrolls; `Try demo` remains visible and its label does not truncate.
6. Hide the entire dock for `AddNewMachine` and `ReauthMachine` overlays. Do not show a disabled remnant.

### Exact copy

**Supporting microcopy:**

```text
Explore a sample workspace offline. No account or gateway required.
```

**Button:**

```text
Try demo
```

**Busy button:**

```text
Opening demo...
```

### Behavior and identifiers

- `OnboardingTestTags.TRY_DEMO_BUTTON = "onboarding_try_demo_button"`
- `OnboardingTestTags.TRY_DEMO_SUPPORTING_TEXT = "onboarding_try_demo_supporting_text"`
- While `isEnteringDemo`, show the existing small loading indicator before `Opening demo...`, disable repeated demo taps, and prevent concurrent probe or Portal submission.
- While a real probe or authentication flow is active, disable `Try demo` without changing its label.
- Busy accessibility announcement: `Opening offline demo`.
- On entry failure, keep the user on onboarding and show: `Demo setup did not finish. No gateway was contacted. Try again.` The action returns to `Try demo`.

---

## `DM-D3`: Persistent demo indicator and clean exit

### Shared status strip

1. Render one shared `DemoModeIndicator` throughout `StudioDeckShell`, including Chats, Agents, Routines, Host, active chat, active rooms, Manage Hosts, and App Settings. Do not reimplement different badges inside each hub.
2. On hub screens, place it directly below `DetachedStudioTopBar` in the existing connection-banner position. On compact active chat or room surfaces where the detached top bar is suppressed, keep it at the top content inset through the existing `connectionBannerContent` path. On wide App Settings, place it above the settings content below the status-bar inset.
3. Show only one shell status strip at a time. Demo mode suppresses the generic disconnected banner and the post-connection permission prompt. If an unexpected demo connection error must be shown, replace the strip's supporting state locally rather than stacking a second banner.
4. Geometry and tone:
   - Full-width `Surface`, `HyloShapeTokens.Large` (`16dp`), `surfaceContainer` with `onSurface` content.
   - Optional `1dp` `outlineVariant` seam for AMOLED separation.
   - Minimum `48dp` height, `12dp` horizontal and `4dp` vertical outer padding, `12dp` horizontal inner padding.
   - Leading `Icons.Rounded.CloudOff`, `18dp`, `onSurfaceVariant`.
   - Status text `labelLargeEmphasized`, maximum one line.
   - Trailing `TextButton` with minimum `48dp` height and `primary` content color.
   - No error container, warning icon, pulsing dot, countdown, or persistent animation.
5. At `320dp`, keep status and exit on one row by using the compact metrics above. Do not ellipsize `Exit demo`. If text expansion forces a choice, wrap the status strip into two `48dp` rows rather than shrink or clip either label.

### Exact strip copy

```text
Demo mode · Offline
```

**Action:**

```text
Exit demo
```

**Identifiers:**

- `StudioDeckTestTags.DEMO_MODE_INDICATOR = "studio_demo_mode_indicator"`
- `StudioDeckTestTags.EXIT_DEMO_BUTTON = "studio_exit_demo_button"`
- `StudioDeckTestTags.EXIT_DEMO_DIALOG = "studio_exit_demo_dialog"`
- `StudioDeckTestTags.EXIT_DEMO_CONFIRM_BUTTON = "studio_exit_demo_confirm_button"`
- `StudioDeckTestTags.EXIT_DEMO_CANCEL_BUTTON = "studio_exit_demo_cancel_button"`
- The strip semantics read: `Demo mode. Offline simulated workspace.`
- The action semantics read: `Exit demo and clear demo data`.

### Other exit entries

Use the same dialog and controller from every path:

1. **Manage Hosts:** Demo machine title `Hylo Demo Studio`, supporting text `Offline simulated workspace`, row action `Exit demo`.
2. **App Settings top section:** Section title `Offline demo`, body `All content is simulated and stored only on this device.`, row action `Exit demo`.
3. **Add machine or Connect gateway while demo is active:** Open the same exit dialog. Successful exit returns to first-run gateway setup; it does not silently start a network probe.
4. **Delete demo host:** Use the same exit dialog. Do not present a second delete-host confirmation.

### Exit confirmation

**Title:**

```text
Exit demo mode?
```

**Body:**

```text
This clears all demo chats, boards, routines, inbox items, edits, and settings from this device. Your real gateway data is not affected. Hylo returns to gateway setup.
```

**Cancel:**

```text
Keep demo
```

**Confirmation:**

```text
Exit demo
```

- Use a standard tonal `AlertDialog`, not an error dialog. `Keep demo` receives initial focus.
- Disable both actions and show the existing loading indicator during the serialized wipe. Do not dismiss until the wipe and navigation decision complete.
- Successful exit returns to `Link your gateway`; no success snackbar is needed because the empty setup state is the completion evidence.
- Failure copy: `Demo data was not fully cleared. Hylo is still offline. Try exiting again.` Keep demo mode fail-closed and keep the dialog available for retry.

---

## `DM-D4`: Simulated action feedback

1. Use the existing inline result or snackbar surface, `SnackbarDuration.Short`, polite live-region semantics, and normal tonal colors. Never use HTTP 500 styling, an error dialog, or a success toast that implies a remote effect.
2. Harmless in-memory edits update the visible demo state, then use the matching copy below. Simulated remote or destructive effects use the exact factual notice below.
3. Do not add a second confirmation just because demo mode is active. Existing production safety confirmations still run where applicable, followed by one demo result notice.
4. Generic fallback for an unlisted host mutation: `Action simulated in offline demo mode. No host was changed.`

| Action | Exact result copy |
| :--- | :--- |
| Save config schema values | `Config saved in demo memory. No host was changed.` |
| Save raw YAML | `YAML saved in demo memory. No host was changed.` |
| Save a workspace file | `File updated in demo memory. No host file was changed.` |
| Delete a workspace file | `File removed from the demo workspace. No host file was changed.` |
| Save `SOUL.md` or profile metadata | `Profile updated in demo memory. No host profile was changed.` |
| Delete a profile | `Profile removed from the demo workspace. No host profile was changed.` |
| Create a Git commit | `Commit created in the demo repository. No host repository was changed.` |
| Push a branch | `Push simulated. No remote repository was contacted.` |
| Open a pull request | `Pull request simulated. No remote repository was contacted.` |
| Run a cron job or test trigger | `Routine completed in demo memory. No host job ran.` |
| Pause or resume a routine | `Routine schedule updated in demo memory. No host schedule was changed.` |
| Create, move, comment on, or update a Kanban task | `Kanban updated in demo memory. No host board was changed.` |
| Approve once, for the session, or deny | `Approval recorded for this demo turn. No command ran.` |
| Save an Always approval rule | `Approval rule saved in demo memory. No command ran.` |
| Start Hermes update | `Update simulated. No host packages were changed.` |
| Reset memory | `Demo memory reset. No host memory was changed.` |
| Stop a process or subagent | `Process stopped in the demo runtime. No host process was signaled.` |
| Save a placeholder environment value | `Placeholder updated in demo memory. No secret was stored.` |
| Reveal a placeholder environment value | `Demo placeholder only. No secret was stored.` |
| Open a live browser stream | `Live browser streaming is unavailable in the offline demo. The browser session is simulated.` |
| Enable background keep-alive | `Background connection is disabled in the offline demo.` |
| Stop a streaming chat reply | `Demo reply stopped. The partial response is saved in this session.` |

---

## `DM-D5`: Demo machine and teammate identities

**Machine display name:** `Hylo Demo Studio`

Use the plan's profile names, canonical session IDs, active flags, seed values, and shape IDs exactly. Provider is deliberately synthetic: `offline-demo`. Model labels are fixtures, not claims about an installed runtime.

| Profile | Display and role | Model | HCT seed and tone hint | Polygon | Canonical session |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `default` | **Mara**, release coordinator | `demo-reasoner-large` | `IrisRelay` `#6246EA`, hue `250°`, crisp electric violet | `COOKIE_9`, monogram `M` | `demo-sess-brief` |
| `research` | **Theo**, evidence analyst | `demo-researcher-large` | `PetrolTeal` `#007A87`, hue `186°`, deep cyan-teal | `CLOVER_4`, monogram `T` | `demo-sess-arch` |
| `ops` | **Priya**, operations engineer | `demo-operator-small` | `CopperSpark` `#D15B24`, hue `19°`, burnt terracotta kept distinct from error red | `PENTAGON`, monogram `P` | `demo-sess-ops` |
| `design` | **June**, product design reviewer | `demo-editor-medium` | `PlumEditorial` `#9E2A6B`, hue `326°`, editorial berry-plum | `SUNNY`, monogram `J` | `demo-sess-design` |

Keep June `isActiveOnHost = false` as pinned by the plan. Her canonical session can be created locally when opened; it is not one of the five initially seeded Chats Hub sessions.

### Profile descriptions and bot titles

| Profile | `description` | `botTitle` |
| :--- | :--- | :--- |
| `default` | `Release coordinator who turns research, checks, and review notes into a clear launch decision.` | `Release desk` |
| `research` | `Evidence analyst who compares implementation options and cites local workspace sources.` | `Evidence review` |
| `ops` | `Operations engineer who watches canaries, routines, rollout gates, and release artifacts.` | `Launch operations` |
| `design` | `Product design reviewer who checks narrow-screen hierarchy, interaction states, and release copy.` | `Design review` |

### Exact `SOUL.md` fixtures

#### `default`: Mara

~~~markdown
# Mara

## Role
Release coordinator for the demo workspace.

## Working style
Lead with the decision. Cite local evidence. Separate verified checks from open work. Keep summaries short enough to act on.

## Boundaries
Never claim a host mutation or network request occurred. Keep edits inside demo memory and name unfinished checks explicitly.
~~~

#### `research`: Theo

~~~markdown
# Theo

## Role
Evidence analyst for architecture and implementation reviews.

## Working style
Compare options on the same criteria. Cite workspace files by path. Prefer a small verified claim over a broad guess.

## Boundaries
Do not invent external sources, benchmark results, or citations. Mark missing evidence and propose the cheapest local check.
~~~

#### `ops`: Priya

~~~markdown
# Priya

## Role
Operations engineer for canaries, routines, and release gates.

## Working style
Report the current state first. Include the metric, window, and remaining gate. Keep rollback and promotion conditions separate.

## Boundaries
Never report a real deploy, process signal, schedule change, or notification. All operational effects stay simulated and local.
~~~

#### `design`: June

~~~markdown
# June

## Role
Product design reviewer for compact Android surfaces and release copy.

## Working style
Check hierarchy before decoration. Test 320dp and 390dp widths, large text, keyboard focus, and recovery states. Name the smallest useful fix.

## Boundaries
Do not hide demo status, truncate exit actions, or use alarm color for routine simulation. Preserve Material 3 Expressive restraint.
~~~

### Seeded room

**Room name:** `Launch room`

1. **Mara:** `The 25% canary is the candidate. What still blocks promotion?`
2. **Theo:** `The transport comparison is ready for review. Local evidence favors the 16 ms batching window.`
3. **Priya:** `The soak is healthy at 38 ms p99. I am waiting for the 30-minute window to close.`
4. **Mara:** `Hold promotion until the soak and release notes are complete.`

A room send from the reviewer appends Mara's simulated reply: `Offline demo reply. The launch gate stays unchanged. Open Routines to inspect the remaining checks.`

---

## `DM-D6`: Chats Hub sessions and full transcript copy

### Roster metadata

| Session ID | Profile | Title | Preview | Source and state | Age at entry |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `demo-sess-brief` | `default` | `Release readiness & launch board` | `Ship the 25% canary and hold promotion until the soak finishes.` | `gui`, pinned, active | 8 minutes |
| `demo-sess-arch` | `research` | `Batching vs immediate flush` | `Use the 16 ms batching window and keep the flush logic in one place.` | `gui`, recent | 26 minutes |
| `demo-sess-cron` | `ops` | `Weekday release digest` | `18 checks passed. Two launch gates remain open.` | `cron`, completed | 2 hours |
| `demo-sess-ops` | `ops` | `Canary soak check` | `The gate stays closed until the 30-minute window completes.` | `gui`, canonical Bot chat | 3 hours |
| `demo-sess-archive` | `default` | `Store listing copy pass` | `Explore every hub in a local demo workspace with no account or network connection.` | `gui`, archived | 3 days |

Optional organization fixture: folder `Release review` (`demo-folder-1`) containing `demo-sess-brief` and `demo-sess-arch`; tag `launch` (`demo-tag-1`) attached to `demo-sess-brief`.

### 1. Flagship: `demo-sess-brief`

**User content:**

```text
Compare the two rollout options, show the pacing config, and give me a board I can check off.
```

**Assistant `reasoning`:**

```text
I compared exposure, tail latency, and rollback cost. The 25% canary meets the 42 ms budget in all four regions. I will keep the recommendation conditional on the unfinished soak check.
```

**Grouped tool rows:**

1. `workspace.read`
   - Label: `Read release gate`
   - Arguments: `path="docs/release-gate.md"`
   - Result: `Loaded 24 changed files and 4 gate checks from the local demo workspace.`
2. `release.metrics`
   - Label: `Query canary metrics`
   - Arguments: `window="30m", deployment="canary-25"`
   - Result: `Simulated fixture: 250 sessions, p99 38 ms, error rate 0.02%.`

Both rows share one settled tool group: `Used 2 tools`. Expand to show the arguments and result summaries above.

**Assistant Markdown content, exactly:**

~~~markdown
# Release readiness

## Recommendation

Ship the **25% canary**, but hold automatic promotion until the 30-minute soak finishes. It keeps the rollback boundary small and stays inside the latency budget.

### Evidence

| Check | 25% canary | Full rollout |
| :--- | ---: | ---: |
| Sessions exposed | 250 | 1,000 |
| p99 first token | 38 ms | 41 ms |
| Error rate | 0.02% | 0.03% |
| Rollback time | 45 s | 90 s |

The full rollout also meets the latency budget, but it exposes four times as many sessions before the soak completes.

## Pacing config

```kotlin
data class ReleaseGate(
    val canaryPercent: Int = 25,
    val soakMinutes: Int = 30,
    val maxP99Ms: Int = 42,
    val maxErrorRate: Double = 0.0005,
)
```

## Review cost

Sorting changed files by risk costs $\mathcal{O}(n \log n)$ before review assignment.

$$
\text{Review budget} = \frac{\text{changed files} \times \text{risk weight}}{\text{reviewers}}
$$

The board below mirrors this recommendation. Checklist changes are stored locally in this demo session.

::blocks{id="d0000001"}
~~~

### GenUI board `d0000001`

Return this board body with `version = 1`. Keep `d0000001` as the standalone directive ID and API path ID.

~~~json
{
  "version": 1,
  "follow_ups": [
    {
      "label": "Explain the canary choice",
      "run": "Explain the canary choice"
    },
    {
      "label": "Draft the release announcement",
      "run": "Draft the release announcement"
    }
  ],
  "blocks": [
    {
      "type": "heading",
      "text": "Release readiness"
    },
    {
      "type": "kpis",
      "items": [
        {
          "label": "Checks passed",
          "value": 18
        },
        {
          "label": "p99 first token",
          "value": 38,
          "unit": "ms"
        },
        {
          "label": "Error rate",
          "value": 0.02,
          "unit": "%"
        },
        {
          "label": "Open blockers",
          "value": 0
        }
      ]
    },
    {
      "type": "chart",
      "kind": "combo",
      "title": "Checks passed this week",
      "x": ["Mon", "Tue", "Wed", "Thu", "Fri"],
      "series": [
        {
          "name": "Target",
          "data": [10, 12, 14, 16, 18]
        },
        {
          "name": "Actual",
          "data": [11, 13, 13, 17, 18]
        }
      ]
    },
    {
      "type": "checklist",
      "title": "Launch gate",
      "items": [
        {
          "text": "Verify regional p99 under 42 ms",
          "done": true
        },
        {
          "text": "Run unit and Compose checks",
          "done": true
        },
        {
          "text": "Finish 30-minute canary soak",
          "done": false
        },
        {
          "text": "Publish release notes",
          "done": false
        }
      ]
    }
  ]
}
~~~

Board invariants:

- Four KPI tiles fill the compact two-column grid without an empty cell.
- The final `Actual` point matches `Checks passed = 18`.
- The initial checklist reads `2 of 4 done`; toggling it updates the count, progress bar, in-memory state, and expanded board without a network request.
- Checklist changes survive navigation, rotation, and expand/collapse. A cold process restart restores the deterministic seed, matching the plan's in-memory backend boundary; exit still wipes all persisted demo residue.
- Checklist row copy wraps cleanly and each full row remains at least `48dp` high.
- `/markdown` fallback:

~~~markdown
# Release readiness

- Checks passed: 18
- p99 first token: 38 ms
- Error rate: 0.02%
- Open blockers: 0

## Launch gate

- [x] Verify regional p99 under 42 ms
- [x] Run unit and Compose checks
- [ ] Finish 30-minute canary soak
- [ ] Publish release notes
~~~

### 2. Research: `demo-sess-arch`

**User content:**

```text
Compare batching every 16 ms with flushing every frame. Keep the recommendation tied to our workspace.
```

**Assistant content:**

~~~markdown
## Decision

Use the **16 ms batching window**. It preserves responsive streaming while avoiding a flush for every rendered frame.

| Criterion | 16 ms batch | Every frame |
| :--- | :--- | :--- |
| Flush calls in a 96-frame burst | 6 | 96 |
| Visible update cadence | About 60 Hz | Up to display rate |
| State handling | One bounded queue | Repeated queue drains |
| Backpressure behavior | Coalesce pending frames | Render every pending frame |

The local pipeline already owns a `FrameBatcher`, so the smaller change is to keep batching there rather than add a second flush policy in the UI.

### Sources

1. `docs/architecture.md`, section **Streaming pipeline**.
2. `src/pipeline.py`, class `FrameBatcher`.
3. `config.yaml`, key `stream.flush_interval_ms`.

No external sources were used for this comparison.
~~~

### 3. Cron: `demo-sess-cron`

**User content:**

```text
Run the weekday release digest and deliver only changes since yesterday.
```

**Assistant content:**

~~~markdown
## Weekday release digest

- **18 checks passed.** Unit and Compose suites are green.
- **Canary is stable.** Current p99 first-token latency is 38 ms with a 0.02% error rate.
- **2 gates remain.** Finish the 30-minute soak and publish the release notes.
- **1 document needs attention.** The architecture note still names a 12 ms flush interval; config uses 16 ms.

### Next action

Keep automatic promotion disabled. Use the checkpoint report in Inbox for the release-note draft.
~~~

### 4. Direct teammate: `demo-sess-ops`

**User 1:**

```text
Priya, what is left before promotion?
```

**Priya 1:**

```text
The soak is at 24 of 30 minutes. No checks are blocked, and p99 remains 38 ms. Hold promotion until the timer finishes and the release notes are published.
```

**User 2:**

```text
Keep the gate closed. I will review the board now.
```

**Priya 2:**

```text
The gate stays closed. I will record the final soak result on the launch board when the window completes.
```

### 5. Archived: `demo-sess-archive`

**User content:**

```text
Reduce the store note to one paragraph and keep the offline claims precise.
```

**Assistant content:**

```text
Explore Chats, Agents, Routines, Unified Inbox, and Host controls in a local demo workspace. Demo mode uses seeded content and simulated replies, requires no account or network connection, and clears its data on exit.
```

---

## `DM-D7`: Canned interactive streaming replies

### Shared sequence and framing

1. Admit the prompt immediately, show the user's message, then start the assistant row.
2. Stream the two reasoning chunks below, run one fast local tool pill, select at most one reply, and stream it by word-safe chunks using the plan's `30ms` default delay. Tests use `0ms`.
3. Every reply starts with `**Offline demo reply.**` and states the local boundary once. Do not append a second disclaimer at the end.
4. Match single-word keys on case-insensitive word boundaries and phrases as complete phrases. Do not match substrings inside larger words. First matching row wins, so a prompt that names both a board and Markdown uses Reply A. Never call a model, external service, or remote tool.
5. Append the user and assistant rows to `DemoGatewayState` so leaving and reopening the session preserves the turn for the current process lifetime. A cold process restart restores the deterministic transcript seed; exit wipes the persisted demo cache.

**Reasoning chunk 1:**

```text
Checking the local demo workspace for a matching seeded response.
```

**Reasoning chunk 2:**

```text
Preparing a simulated answer. Network access stays blocked.
```

**Tool:**

- Name: `demo_workspace_lookup`
- Label: `Local demo lookup`
- Argument summary: first 48 characters of the prompt, trimmed, with no attachments or secrets logged
- Result: `Matched local demo fixtures. 0 network requests.`

### Reply A: release, board, KPI, chart, checklist, or canary

Trigger keys: `release`, `board`, `kpi`, `chart`, `checklist`, `canary`.

~~~markdown
**Offline demo reply.** This response is generated locally. No prompt or request left the device.

The seeded launch gate has **2 completed checks and 2 open checks**. The 25% canary reports `38 ms` p99 first-token latency and `0.02%` errors.

Next, finish the soak and publish the release notes. Open **Release readiness & launch board** to inspect the chart and toggle checklist items.
~~~

### Reply B: Markdown, code, math, LaTeX, table, or formatting

Trigger keys: `markdown`, `code`, `math`, `latex`, `table`, `format`.

~~~markdown
**Offline demo reply.** This local response demonstrates Hylo's renderer without a gateway.

## Formatting sample

| Block | Rendered example |
| :--- | :--- |
| Inline code | `local = true` |
| Math | $p_{99} = 38\,\mathrm{ms}$ |
| Code block | Kotlin below |

```kotlin
val reply = DemoReply(
    source = "local",
    networkRequests = 0,
)
```

Use **Release readiness & launch board** for the full editorial example with headings, a GFM table, display math, tools, and GenUI.
~~~

### Reply C: Inbox, routine, Kanban, cron, or artifact

Trigger keys: `inbox`, `routine`, `kanban`, `cron`, `artifact`.

~~~markdown
**Offline demo reply.** This operations summary comes from local demo state. No host was contacted.

- **Routines:** 3 cron jobs and 2 event triggers are seeded.
- **Kanban:** 1 task is running, 1 is ready, 1 is in review, and 2 are done. One reviewer-tour task remains in Todo.
- **Inbox:** 3 unread items need review. The artifact result includes a Markdown report and a CSV file.

Open **Routines** or **Unified Inbox** to change local state. Exiting demo clears those changes.
~~~

### Reply D: fallback for every other prompt

~~~markdown
**Offline demo reply.** Your message stayed on this device and no external request was made.

Choose a seeded path:

- `Show the launch board`
- `Demonstrate Markdown`
- `Summarize my routines`

This is a canned response, not a live model answer.
~~~

---

## `DM-D8`: Routines, triggers, blueprints, and Kanban

### Cron jobs

All timestamps derive from the entry timezone `America/New_York`. Run history uses relative offsets, not fixed dates. Delivery and notification effects are simulated locally; entering demo never posts to the Android notification shade.

| Job ID and name | Profile | Schedule and prompt | Delivery | Seeded history |
| :--- | :--- | :--- | :--- | :--- |
| `demo-cron-release-digest`: **Weekday release digest** | `ops` | Weekdays at 9:00 AM. `Summarize launch checks, open gates, and new release artifacts since the previous weekday.` | Weekday digest in Unified Inbox | Today: completed, created inbox `1001`. Yesterday: completed. |
| `demo-cron-docs-drift`: **Documentation drift check** | `research` | Daily at 7:00 AM. `Compare documented streaming values with config.yaml and report only actionable drift.` | Inbox on warning; failures always visible | Today: warning, created inbox `1003`. Yesterday: completed with no drift. |
| `demo-cron-weekly-metrics`: **Monday launch metrics** | `default` | Mondays at 8:30 AM. `Compile weekly check totals, chart the target and actual series, and save a Markdown report.` | Unified Inbox with artifact | Last Monday: completed, 18 checks passed. Prior Monday: completed, 16 checks passed. |

### Event triggers

| Trigger ID and name | Event | Action and delivery | Latest history |
| :--- | :--- | :--- | :--- |
| `demo-trigger-review-handoff`: **Kanban review handoff** | A task enters `review` on `demo-sprint` | Create a Kanban result in Unified Inbox with board and task metadata | Inbox `1005` created for narrow-screen board review |
| `demo-trigger-routine-warning`: **Routine warning alert** | A cron run finishes with `warning` | Create an attention result and retain it until read | Inbox `1003` created for documentation drift |

### Blueprints

| Blueprint | Description | Default schedule |
| :--- | :--- | :--- |
| **Daily project brief** | `Summarize changed files, open checks, and the next useful action in one short briefing.` | Weekdays at 9:00 AM |
| **Watch routine warnings** | `Create an attention item when a selected routine ends with warning or failure.` | Event-driven |
| **Weekly documentation review** | `Compare current config values with local documentation and list only supported corrections.` | Fridays at 3:00 PM |

Instantiating a blueprint creates only in-memory demo state and uses the routine result copy from `DM-D4`.

### Kanban board

**Board:** `Launch Review Sprint`
**Slug:** `demo-sprint`
**Workflow:** `todo`, `ready`, `running`, `review`, `done`

| ID and column | Title and description | Assignee | Priority | Detail copy |
| :--- | :--- | :--- | :--- | :--- |
| `demo-task-1`, `done` | **Seed the release workspace**. `Create local docs, config, pipeline, and artifact fixtures for the review.` | `default` | `P1` | Comment from Mara: `Workspace and fixtures are ready.` Run log: `Completed locally. 12 demo fixtures written.` |
| `demo-task-2`, `ready` | **Review transport comparison**. `Check the 16 ms recommendation against the pipeline notes and current config.` | `research` | `P1` | Comment from Theo: `Sources are attached in docs/architecture.md and src/pipeline.py.` |
| `demo-task-3`, `running` | **Measure canary soak results**. `Record p99, error rate, and remaining time for the 25% canary.` | `ops` | `P1` | Comment from Priya: `24 of 30 minutes complete. No errors above the gate.` Run log: `Checkpoint written at minute 24.` |
| `demo-task-4`, `review` | **Verify narrow-screen board layout**. `Check the launch board at 320dp and 390dp, including checklist state and large text.` | `design` | `P1` | Comments from June: `Both widths pass. Checklist rows keep their 48dp targets.` Mara: `Review requested. Keep the two open gates visible.` |
| `demo-task-5`, `done` | **Publish pacing configuration**. `Set the shared stream flush interval to 16 ms and record the change.` | `ops` | `P2` | Run log: `Config fixture updated. stream.flush_interval_ms=16.` |
| `demo-task-6`, `todo` | **Draft the reviewer tour**. `List the shortest path through chat, board, agents, routines, inbox, and host without adding tour chrome.` | `design` | `P2` | Comment from June: `Start with the pinned launch-board session, then let reviewers choose the order.` |

Task creation, movement, comments, and dispatch remain local. Use `@default`, `@research`, `@ops`, and `@design` only as assignee profile identifiers.

---

## `DM-D9`: Unified Inbox content and notification fixtures

Seed exactly six items with `hasFullBody = true`. Items `1001`, `1002`, and `1003` are unread. Items `1004`, `1005`, and `1006` are read. The resulting unread count is 3: two delivery items and one results item.

### `1001`: unread delivery digest

- **Source:** `cron`
- **Source ref:** `demo-cron-release-digest`
- **Category:** `digest`
- **Profile:** `ops`
- **Title:** `Weekday launch digest: 2 gates remain`
- **Summary:** `18 checks passed. The canary is stable. Finish the soak and release notes.`
- **Age:** 2 hours

**Body:**

~~~markdown
## Launch digest

- **18 checks passed.** Unit and Compose suites are green.
- **Canary is stable.** Current p99 first-token latency is 38 ms with a 0.02% error rate.
- **2 gates remain.** Finish the 30-minute soak and publish release notes.

Source: Launch Review Sprint / Measure canary soak results.
~~~

### `1002`: unread delivery briefing

- **Source:** `routine`
- **Source ref:** `demo-sess-brief`
- **Category:** `briefing`
- **Profile:** `default`
- **Title:** `Morning briefing: release review`
- **Summary:** `Review the narrow-screen board, hold promotion, and use the checkpoint artifact.`
- **Age:** 50 minutes

**Body:**

~~~markdown
## Today

1. Review **Verify narrow-screen board layout** in the Launch Review Sprint.
2. Keep the 25% canary closed until the 30-minute soak completes.
3. Use `canary-checkpoint.md` for the release-note draft.

No external work is required for this demo workspace.
~~~

### `1003`: unread attention result

- **Source:** `cron`
- **Source ref:** `demo-cron-docs-drift`
- **Category:** `report`
- **Profile:** `research`
- **Status:** `warning`
- **Attention:** `true`
- **Title:** `Documentation drift found in release gate`
- **Summary:** `Architecture notes say 12 ms. The current config uses 16 ms.`
- **Age:** 3 hours

**Body:**

~~~markdown
## Drift detected

`docs/architecture.md` names a **12 ms** flush interval. `config.yaml` sets `stream.flush_interval_ms` to **16 ms**.

### Required correction

Update the architecture note to 16 ms, or document a supported exception before full rollout.

Evidence: `src/pipeline.py` uses the shared `FrameBatcher` interval from config.
~~~

### `1004`: read artifact result with files

- **Source:** `artifact`
- **Source ref:** `demo-cron-weekly-metrics`
- **Category:** `report`
- **Profile:** `ops`
- **Status:** `info`
- **Title:** `Canary checkpoint report is ready`
- **Summary:** `The 24-minute checkpoint includes a Markdown report and regional CSV data.`
- **Age:** 20 minutes

**Body:**

~~~markdown
## Canary checkpoint

The 25% canary has completed 24 of 30 soak minutes. Current p99 first-token latency is 38 ms and the error rate is 0.02%.

### Files

- `canary-checkpoint.md`: decision summary and gate state
- `regional-latency.csv`: four regional p50 and p99 samples

These files open from local demo storage. No download is requested.
~~~

**Artifact metadata:** Use `source = "artifact"` so the existing Files filter matches. Store these records in the backend's artifact/file metadata field and mirror the paths in the virtual workspace:

~~~json
{
  "artifacts": [
    {
      "name": "canary-checkpoint.md",
      "mimeType": "text/markdown",
      "path": "/home/demo/project/artifacts/canary-checkpoint.md"
    },
    {
      "name": "regional-latency.csv",
      "mimeType": "text/csv",
      "path": "/home/demo/project/artifacts/regional-latency.csv"
    }
  ]
}
~~~

**`canary-checkpoint.md` content:**

~~~markdown
# Canary checkpoint

- Window: 24 of 30 minutes
- Deployment: 25% canary
- Sessions: 250
- p99 first token: 38 ms
- Error rate: 0.02%
- Decision: hold automatic promotion
~~~

**`regional-latency.csv` content:**

~~~csv
region,p50_ms,p99_ms
us-east,14,34
eu-central,19,36
ap-northeast,22,38
us-west,17,35
~~~

### `1005`: read Kanban result

- **Source:** `kanban`
- **Source ref:** `demo-sprint/demo-task-4`
- **Category:** `kanban`
- **Profile:** `design`
- **Title:** `Review requested: Narrow-screen board layout`
- **Summary:** `June moved the board-layout task to Review with 320dp and 390dp evidence.`
- **Age:** 12 minutes

**Body:**

~~~markdown
## Review requested

**Verify narrow-screen board layout** is ready for review in **Launch Review Sprint**.

Evidence:

- 320dp and 390dp layouts keep all four KPIs visible in two columns.
- Checklist rows retain 48dp touch targets.
- Toggling a checklist item preserves state after board expand and collapse.

Open the Kanban card to inspect comments and run history.
~~~

### `1006`: read activity item

- **Source:** `cron`
- **Source ref:** `demo-cron-docs-drift`
- **Category:** `routine`
- **Profile:** `research`
- **Title:** `Documentation drift check completed with 1 warning`
- **Summary:** `The local scan finished and created one attention result.`
- **Age:** 3 hours

**Body:**

~~~markdown
## Run activity

- Job: Documentation drift check
- Result: warning
- Files scanned: 3
- Findings: 1
- Output: Inbox item 1003

This is a read-neutral activity record.
~~~

### Notification Control Plane fixtures

**Job rules:**

1. `demo-cron-release-digest`: `digest`, failures always visible, collapse repeats.
2. `demo-cron-docs-drift`: `failures`, warnings create attention, exclude noise.
3. `demo-cron-weekly-metrics`: `inbox_only`, artifact results retained for 30 days.

**Schedules:**

1. `Quiet hours`: enabled, 10:00 PM to 7:00 AM, `America/New_York`.
2. `Weekday digest`: enabled, 9:00 AM on weekdays, `America/New_York`.

**Historic notification events:**

1. `held_quiet`: `Monday launch metrics held for quiet hours.`
2. `held_digest`: `Weekday release digest held until the 9:00 AM slot.`
3. `pushed`: `Documentation drift warning delivered outside quiet hours.`

These are seeded historical control-plane records only. They do not cause real notification posts during demo entry or exploration.

---

## `DM-D10`: Play Console Sign-in details copy check

The exact quoted labels below match `DM-D1`, `DM-D2`, and `DM-D3`: `Link your gateway` is the existing onboarding heading, `Try demo` is the first-run outlined action, and `Exit demo` is the persistent strip action.

Paste this text without adding a trailing newline:

```text
No account, server, or network connection is required to review Hylo.

1. Launch Hylo. On the "Link your gateway" screen, tap "Try demo".
2. Explore all hubs offline: Chats (Markdown, code, LaTeX, interactive GenUI board), Agents, Routines/Kanban, Unified Inbox, and Host tabs.
3. Send any chat message to test simulated streaming replies.
4. Tap "Exit demo" in the demo banner to clear all demo data and return to setup.
```

**Verified character count:** `421 / 500`, including line breaks and excluding a trailing newline. Remaining budget: 79 characters.

The coder must reproduce this block verbatim in `docs/play-store/PLAY_STORE_SUBMISSION.md` and Play Console. If any UI label changes later, recalculate the count and update this direction, the Play submission guide, and the Console instructions together.

---

## `DM-D11`: Acceptance gate for implementation and creative review

1. **Immediate entry:** On a fresh install at `320dp` and `390dp`, `Try demo` and its microcopy are visible in the initial viewport without scrolling. The real gateway and Portal actions retain higher emphasis.
2. **Overlay hygiene:** No demo action appears in Add machine or Reauth overlays.
3. **Persistent truth:** `Demo mode · Offline` remains visible across all four hubs, active chat, rooms, Manage Hosts, and Settings. It never uses error color and never shares the screen with a second offline banner.
4. **Safe exit:** Every exit path uses the exact dialog copy. Cancel preserves state; confirm wipes it and returns to `Link your gateway`.
5. **Action honesty:** Every destructive or host-mutation control returns the matching local notice. No control claims a real deploy, push, update, process signal, notification, or credential write.
6. **Fixture counts:** 4 profiles, 5 sessions, 1 GenUI board, 3 cron jobs, 2 triggers, 3 blueprints, 6 Kanban tasks, and 6 Inbox items match this document and the plan.
7. **Flagship rendering:** The pinned session shows H1, H2, H3, a GFM table, Kotlin, inline and display LaTeX, collapsed reasoning, two grouped tools, and `::blocks{id="d0000001"}` in that order.
8. **Board coherence:** Four KPIs, five chart points per series, and a `2 of 4` checklist match the transcript. Checklist changes survive navigation, rotation, and expand/collapse; cold restart restores the deterministic seed.
9. **Alive but offline:** Every non-empty reviewer prompt produces reasoning, one local tool pill, word-safe streamed text, completion, and a locally retained turn for the current process lifetime. All four reply paths identify the offline simulation.
10. **Inbox filters:** Digests, Briefings, Attention, Files, Kanban, Activity, and Unread all return the intended seeded items. Files exposes both local artifacts without a remote URL.
11. **Accessibility:** All controls meet `48dp`, TalkBack names describe the simulated state, large text does not clip exit actions, and fixed chrome passes real hit-testing without occluding content.
12. **Copy integrity:** No em dash, placeholder Latin, fake personal contact data, external seeded URL, or real secret appears in the fixture copy. Play instructions remain exactly 421 characters with the locked labels.
