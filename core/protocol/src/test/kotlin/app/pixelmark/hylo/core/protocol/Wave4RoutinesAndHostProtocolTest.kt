package app.pixelmark.hylo.core.protocol

import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Wave4RoutinesAndHostProtocolTest {

    @Test
    fun `cron job, blueprint, and runs decode canonical gateway payloads`() {
        val jobJson = """
            {
              "id": "job-morning-brief",
              "name": "Morning Brief",
              "prompt": "Summarize overnight PRs",
              "schedule_display": "0 8 * * 1-5",
              "repeat": { "times": null, "completed": 4 },
              "enabled": true,
              "state": "scheduled",
              "deliver": "inbox",
              "profile_name": "default"
            }
        """.trimIndent()
        val job = HyloJson.decodeFromString(CronJobItem.serializer(), jobJson)
        assertEquals("job-morning-brief", job.id)
        assertEquals("Morning Brief", job.displayTitle)
        assertEquals("inbox", job.deliverDisplay)
        assertEquals(4, job.repeat?.completed)

        val runsJson = """
            {
              "runs": [
                {
                  "id": "local-cron-run-1",
                  "source": "cron",
                  "title": "Morning Brief",
                  "preview": "3 PRs merged overnight.",
                  "started_at": "2026-12-15T08:00:00Z",
                  "message_count": 4,
                  "tool_call_count": 2,
                  "input_tokens": 1200,
                  "output_tokens": 350,
                  "is_active": false
                },
                {
                  "id": "cron_output:job-morning-brief:latest",
                  "source": "cron_output",
                  "title": "Script output",
                  "preview": "OK"
                }
              ],
              "limit": 20
            }
        """.trimIndent()
        val runs = HyloJson.decodeFromString(CronRunsResponse.serializer(), runsJson)
        assertEquals(2, runs.runs.size)
        assertTrue(runs.runs[0].canOpenInChat)
        assertFalse(runs.runs[1].canOpenInChat)
    }

    @Test
    fun `kanban board snapshot, workflow, and dispatch payloads decode accurately`() {
        val boardJson = """
            {
              "columns": [
                {
                  "name": "ready",
                  "tasks": [
                    {
                      "id": "t-101",
                      "title": "Ship Wave 4",
                      "status": "ready",
                      "assignee": "coder",
                      "priority": 1,
                      "comment_count": 2
                    }
                  ]
                }
              ],
              "tenants": ["default"],
              "assignees": ["coder"],
              "latest_event_id": 42,
              "now": 1797299000
            }
        """.trimIndent()
        val board = HyloJson.decodeFromString(KanbanBoardSnapshotResponse.serializer(), boardJson)
        assertEquals(1, board.columns.size)
        assertEquals("t-101", board.columns.first().tasks.first().id)
        assertEquals(2, board.columns.first().tasks.first().commentCount)

        val dispatchJson = """
            {
              "spawned": [["t-101", "coder", "/tmp/ws"]],
              "promoted": []
            }
        """.trimIndent()
        val dispatch = HyloJson.decodeFromString(KanbanDispatchResponse.serializer(), dispatchJson)
        assertEquals(1, dispatch.spawnedCount)
    }

    @Test
    fun `git status supports null response for non-repository directory`() {
        val nonRepo = HyloJson.decodeFromString(GitStatusResponse.serializer().nullable, "null")
        assertNull(nonRepo)

        val repoJson = """
            {
              "branch": "main",
              "ahead": 2,
              "behind": 0,
              "staged": 1,
              "unstaged": 2,
              "untracked": 1,
              "files": [
                { "path": "README.md", "staged": true, "unstaged": false, "untracked": false, "conflicted": false }
              ]
            }
        """.trimIndent()
        val status = HyloJson.decodeFromString(GitStatusResponse.serializer().nullable, repoJson)
        assertEquals("main", status?.branch)
        assertEquals(1, status?.files?.size)
    }

    @Test
    fun `env secret request and reveal response redact values in toString`() {
        val secretValue = "sk-super-secret-token-99999"
        val update = EnvVarUpdateRequest(key = "OPENAI_API_KEY", value = secretValue, profile = "default")
        val reveal = EnvVarRevealResponse(key = "OPENAI_API_KEY", value = secretValue)

        assertFalse(update.toString().contains(secretValue))
        assertTrue(update.toString().contains("<redacted>"))
        assertFalse(reveal.toString().contains(secretValue))
        assertTrue(reveal.toString().contains("<redacted>"))
    }

    @Test
    fun `gateway event decoder handles cron changed, subagent activity, and terminal output`() {
        val cronEvent = decodeGatewayEvent(
            GatewayEvent.EVENT_CRON_CHANGED,
            buildJsonObject { put("broadcast_id", JsonPrimitive("bc-1")) },
        )
        assertTrue(cronEvent is GatewayEvent.CronChanged)

        val subagentEvent = decodeGatewayEvent(
            GatewayEvent.EVENT_SUBAGENT_PROGRESS,
            buildJsonObject {
                put("subagent_id", JsonPrimitive("sub-7"))
                put("goal", JsonPrimitive("Run unit tests"))
                put("status", JsonPrimitive("running"))
            },
        )
        assertTrue(subagentEvent is GatewayEvent.SubagentActivity)
        assertEquals("sub-7", (subagentEvent as GatewayEvent.SubagentActivity).payload.subagentId)

        val termEvent = decodeGatewayEvent(
            GatewayEvent.EVENT_AGENT_TERMINAL_OUTPUT,
            buildJsonObject {
                put("process_id", JsonPrimitive("proc-3"))
                put("chunk", JsonPrimitive("BUILD SUCCESSFUL\n"))
            },
        )
        assertTrue(termEvent is GatewayEvent.AgentTerminalOutput)
        assertEquals("proc-3", (termEvent as GatewayEvent.AgentTerminalOutput).payload.processId)

        val triggersEvent = decodeGatewayEvent(
            GatewayEvent.EVENT_TRIGGERS_CHANGED,
            buildJsonObject { put("broadcast_id", JsonPrimitive("bc-trig-1")) },
        )
        assertTrue(triggersEvent is GatewayEvent.TriggersChanged)
        assertEquals("bc-trig-1", (triggersEvent as GatewayEvent.TriggersChanged).payload.broadcastId)
    }

    @Test
    fun `event trigger payloads decode filters and redact signing secrets`() {
        val secret = "whsec_live_secret_value_12345"
        val json = """
            {
              "id": "trig-gh-1",
              "name": "PR Review Bot",
              "source": "github",
              "profile": "reviewer",
              "enabled": true,
              "filter_expr": {
                "event_type": "pull_request.opened",
                "repo": "snakepit/hylo",
                "branch": "main"
              },
              "prompt": "Review this PR diff",
              "deliver": "teammate",
              "cooldown_s": 120,
              "max_runs_per_day": 15,
              "runs_today": 3,
              "last_triggered_at": "2026-12-16T08:15:30-05:00",
              "last_status": "dispatched",
              "webhook_url": "https://hermes.example/hooks/trig-gh-1",
              "has_signing_secret": true,
              "signing_secret": "$secret"
            }
        """.trimIndent()
        val item = HyloJson.decodeFromString(EventTriggerItem.serializer(), json)
        assertEquals("trig-gh-1", item.id)
        assertEquals("GITHUB", item.sourceDisplayLabel)
        assertEquals("reviewer", item.effectiveProfile)
        assertEquals(120, item.cooldownSeconds)
        assertEquals(3, item.runsToday)
        assertTrue(item.filterExpr.summary().contains("repo=snakepit/hylo"))
        assertFalse(item.toString().contains(secret))
        assertTrue(item.toString().contains("[REDACTED]"))

        val rotateResp = EventTriggerRotateSecretResponse(
            signingSecret = secret,
            webhookUrl = "https://hermes.example/hooks/trig-gh-1",
        )
        assertFalse(rotateResp.toString().contains(secret))
        assertTrue(rotateResp.toString().contains("[REDACTED]"))
    }

    @Test
    fun `kanban responses decode float epochs, nulls, object collections, and map columns resiliently`() {
        val messyBoardJson = """
            {
              "columns": [
                {
                  "name": "ready",
                  "tasks": [
                    {
                      "id": 15,
                      "title": "Fix populated Kanban board",
                      "body": null,
                      "assignee": "coder",
                      "status": "ready",
                      "priority": "high",
                      "created_at": 1797435224.8123,
                      "started_at": "2026-12-16T08:00:00Z",
                      "completed_at": null,
                      "comment_count": null,
                      "progress": 0.5,
                      "link_counts": { "parents": null, "children": 2 },
                      "result": { "ok": true, "summary": "Cached" },
                      "skills": null
                    },
                    {
                      "id": "t-16",
                      "title": "Parse SQLite string skills",
                      "priority": null,
                      "comment_count": 2.0,
                      "progress": { "step": 2, "total": 4 },
                      "skills": "[\"kotlin\", \"compose\"]"
                    },
                    null
                  ]
                }
              ],
              "tenants": [null, "default"],
              "assignees": [null, "coder", { "name": "architect" }],
              "latest_event_id": null,
              "now": 1797435224.918
            }
        """.trimIndent()
        val messyBoard = HyloJson.decodeFromString(KanbanBoardSnapshotResponse.serializer(), messyBoardJson)
        assertEquals(1, messyBoard.columns.size)
        val tasks = messyBoard.columns.first().tasks
        assertEquals(2, tasks.size)
        assertEquals("15", tasks[0].id)
        assertEquals(1, tasks[0].priority)
        assertEquals(0, tasks[0].commentCount)
        assertEquals(emptyList<String>(), tasks[0].skills)
        assertEquals(0, tasks[1].priority)
        assertEquals(2, tasks[1].commentCount)
        assertEquals(listOf("kotlin", "compose"), tasks[1].skills)
        assertEquals(listOf("default"), messyBoard.tenants)
        assertEquals(listOf("coder", "architect"), messyBoard.assignees)
        assertEquals(0L, messyBoard.latestEventId)
        assertEquals(1797435224L, messyBoard.now)

        val mapColumnsJson = """
            {
              "columns": {
                "triage": [],
                "todo": [
                  { "id": 7, "title": "Fix map columns" }
                ]
              }
            }
        """.trimIndent()
        val mapColumnsBoard = HyloJson.decodeFromString(KanbanBoardSnapshotResponse.serializer(), mapColumnsJson)
        assertEquals(2, mapColumnsBoard.columns.size)
        assertEquals("triage", mapColumnsBoard.columns[0].name)
        assertEquals("todo", mapColumnsBoard.columns[1].name)
        assertEquals("7", mapColumnsBoard.columns[1].tasks.first().id)

        val detailJson = """
            {
              "task": {
                "id": 15,
                "title": "Fix populated Kanban board",
                "created_at": 1797435224.8123
              },
              "comments": [
                {
                  "id": 9,
                  "task_id": 15,
                  "author": "coder",
                  "body": "Looks good",
                  "created_at": "2026-12-16T08:01:00Z"
                }
              ],
              "events": [
                {
                  "id": 100,
                  "task_id": 15,
                  "kind": "run.started",
                  "created_at": 1797435224.9,
                  "run_id": "run-9"
                }
              ],
              "links": {
                "parents": [{ "id": "t-1" }],
                "children": null
              },
              "link_tasks": {
                "t-1": { "title": "Parent", "status": "done" }
              },
              "runs": [
                {
                  "id": 9,
                  "task_id": 15,
                  "status": "completed",
                  "started_at": 1797435220.5,
                  "ended_at": "2026-12-16T08:05:00Z"
                }
              ]
            }
        """.trimIndent()
        val detail = HyloJson.decodeFromString(KanbanTaskDetailResponse.serializer(), detailJson)
        assertEquals("15", detail.task?.id)
        assertEquals(1, detail.comments.size)
        assertEquals("15", detail.comments.first().taskId)
        assertEquals(1, detail.events.size)
        assertEquals(listOf("t-1"), detail.links?.parents)
        assertEquals(emptyList<String>(), detail.links?.children)
        assertEquals(1, detail.linkTasks.size)
        assertEquals("t-1", detail.linkTasks.first().id)
        assertEquals("Parent", detail.linkTasks.first().title)
        assertEquals(1, detail.runs.size)

        val countDispatch = HyloJson.decodeFromString(KanbanDispatchResponse.serializer(), """{"spawned":2}""")
        assertEquals(2, countDispatch.spawnedCount)
        val nullDispatch = HyloJson.decodeFromString(KanbanDispatchResponse.serializer(), """{"spawned":null}""")
        assertEquals(0, nullDispatch.spawnedCount)
    }
}
