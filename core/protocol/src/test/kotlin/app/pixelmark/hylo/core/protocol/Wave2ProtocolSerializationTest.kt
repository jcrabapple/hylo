package app.pixelmark.hylo.core.protocol

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Wave2ProtocolSerializationTest {

    @Test
    fun canonicalClientIdentity_supportsWebappSurfaceAndNormalizesNameForGatewayWire() {
        val rawIdentity = CanonicalClientIdentity(
            kind = "webapp",
            name = "Hylo",
            version = "0.2.0",
        )
        assertEquals("webapp", rawIdentity.kind)
        assertEquals("Hylo", rawIdentity.name)
        assertEquals("0.2.0", rawIdentity.version)

        val normalized = rawIdentity.normalizedForGateway()
        assertEquals("hylo", normalized.name)
        assertEquals("webapp", normalized.kind)
        assertEquals("0.2.0", normalized.version)

        val createParams = CanonicalCreateParams(
            profile = "coder",
            source = "gui",
            client = normalized,
        )
        val encodedCreate = HyloJson.encodeToString(createParams)
        assertTrue(encodedCreate.contains("\"source\":\"gui\""))
        assertTrue(encodedCreate.contains("\"profile\":\"coder\""))
        assertTrue(encodedCreate.contains("\"kind\":\"webapp\""))
        assertTrue(encodedCreate.contains("\"name\":\"hylo\""))
        assertTrue(encodedCreate.contains("\"version\":\"0.2.0\""))
        assertFalse(encodedCreate.contains(":null"))

        val helloParams = ClientHelloParams(
            capabilities = ClientCapabilitiesParams(
                serverRequests = true,
                client = rawIdentity,
            ),
        )
        val encodedHello = HyloJson.encodeToString(helloParams)
        assertTrue(encodedHello.contains("\"kind\":\"webapp\""))
        assertTrue(encodedHello.contains("\"name\":\"Hylo\""))
        assertFalse(encodedHello.contains(":null"))
    }

    @Test
    fun allWave2RpcParams_omitNullOptionalsWithStrictExplicitNullsFalse() {
        val encodedFrames = listOf(
            GatewayMethods.SESSION_LIST to HyloJson.encodeToString(
                JsonRpcRequest(
                    id = "r-list",
                    method = GatewayMethods.SESSION_LIST,
                    params = CanonicalListParams(profile = "default", scope = "stored", picker = true, limit = 50),
                ),
            ),
            GatewayMethods.SESSION_CREATE to HyloJson.encodeToString(
                JsonRpcRequest(
                    id = "r-create",
                    method = GatewayMethods.SESSION_CREATE,
                    params = CanonicalCreateParams(
                        profile = "default",
                        source = "gui",
                        client = CanonicalClientIdentity.hylo("0.2.0"),
                    ),
                ),
            ),
            GatewayMethods.SESSION_RESUME to HyloJson.encodeToString(
                JsonRpcRequest(
                    id = "r-resume",
                    method = GatewayMethods.SESSION_RESUME,
                    params = CanonicalResumeParams(sessionId = "sess-1", profile = "default", omitMessages = true),
                ),
            ),
            GatewayMethods.SESSION_TRANSCRIPT to HyloJson.encodeToString(
                JsonRpcRequest(
                    id = "r-tx",
                    method = GatewayMethods.SESSION_TRANSCRIPT,
                    params = StoredTranscriptParams(sessionId = "sess-1", profile = "default", order = "latest", limit = 100),
                ),
            ),
            GatewayMethods.SESSION_TITLE to HyloJson.encodeToString(
                JsonRpcRequest(
                    id = "r-title",
                    method = GatewayMethods.SESSION_TITLE,
                    params = SessionTitleParams(sessionId = "sess-1", profile = "default", title = "Wave 2 Architecture"),
                ),
            ),
            GatewayMethods.SESSION_ARCHIVE to HyloJson.encodeToString(
                JsonRpcRequest(
                    id = "r-arch",
                    method = GatewayMethods.SESSION_ARCHIVE,
                    params = SessionArchiveParams(sessionId = "sess-1", archived = true),
                ),
            ),
            GatewayMethods.SESSION_DELETE to HyloJson.encodeToString(
                JsonRpcRequest(
                    id = "r-del",
                    method = GatewayMethods.SESSION_DELETE,
                    params = SessionDeleteParams(sessionId = "sess-1"),
                ),
            ),
            GatewayMethods.SESSION_CLOSE to HyloJson.encodeToString(
                JsonRpcRequest(
                    id = "r-close",
                    method = GatewayMethods.SESSION_CLOSE,
                    params = SessionCloseParams(sessionId = "sess-1"),
                ),
            ),
            GatewayMethods.SESSION_UNDO to HyloJson.encodeToString(
                JsonRpcRequest(
                    id = "r-undo",
                    method = GatewayMethods.SESSION_UNDO,
                    params = SessionUndoParams(sessionId = "sess-1"),
                ),
            ),
            GatewayMethods.SESSION_EVENTS_SINCE to HyloJson.encodeToString(
                JsonRpcRequest(
                    id = "r-since",
                    method = GatewayMethods.SESSION_EVENTS_SINCE,
                    params = CanonicalEventsParams(sessionId = "sess-1", lastSequence = 14L, lastSeen = 14L),
                ),
            ),
            GatewayMethods.PROMPT_SUBMIT to HyloJson.encodeToString(
                JsonRpcRequest(
                    id = "r-submit",
                    method = GatewayMethods.PROMPT_SUBMIT,
                    params = CanonicalSubmitParams(
                        sessionId = "sess-1",
                        text = "Draw a Sprint KPI board",
                        submissionId = "sub-uuid-1",
                        clarifyBatch = true,
                    ),
                ),
            ),
            GatewayMethods.SESSION_STEER to HyloJson.encodeToString(
                JsonRpcRequest(
                    id = "r-steer",
                    method = GatewayMethods.SESSION_STEER,
                    params = SessionSteerParams(
                        sessionId = "sess-1",
                        executionGeneration = 3L,
                        text = "Focus on Android phones",
                    ),
                ),
            ),
            GatewayMethods.SESSION_INTERRUPT to HyloJson.encodeToString(
                JsonRpcRequest(
                    id = "r-stop",
                    method = GatewayMethods.SESSION_INTERRUPT,
                    params = SessionInterruptParams(
                        sessionId = "sess-1",
                        executionGeneration = 3L,
                        holdQueue = true,
                    ),
                ),
            ),
            GatewayMethods.PROMPT_STEER_QUEUED to HyloJson.encodeToString(
                JsonRpcRequest(
                    id = "r-sq",
                    method = GatewayMethods.PROMPT_STEER_QUEUED,
                    params = PromptSteerQueuedParams(sessionId = "sess-1", admissionId = "adm-2"),
                ),
            ),
            GatewayMethods.PROMPT_REPLACE_QUEUED to HyloJson.encodeToString(
                JsonRpcRequest(
                    id = "r-rq",
                    method = GatewayMethods.PROMPT_REPLACE_QUEUED,
                    params = PromptReplaceQueuedParams(
                        sessionId = "sess-1",
                        admissionId = "adm-2",
                        submissionId = "sub-uuid-2",
                        text = "Updated queued prompt",
                    ),
                ),
            ),
            GatewayMethods.PROMPT_RESUME_QUEUE to HyloJson.encodeToString(
                JsonRpcRequest(
                    id = "r-resq",
                    method = GatewayMethods.PROMPT_RESUME_QUEUE,
                    params = PromptResumeQueueParams(sessionId = "sess-1"),
                ),
            ),
            GatewayMethods.IMAGE_ATTACH_BYTES to HyloJson.encodeToString(
                JsonRpcRequest(
                    id = "r-img",
                    method = GatewayMethods.IMAGE_ATTACH_BYTES,
                    params = ImageAttachBytesParams(
                        sessionId = "sess-1",
                        contentBase64 = "aGVsbG8=",
                        filename = "photo.jpg",
                    ),
                ),
            ),
        )

        assertEquals(17, encodedFrames.size)
        for ((method, json) in encodedFrames) {
            assertFalse("Method '$method' emitted forbidden :null property in $json", json.contains(":null"))
            assertTrue("Method '$method' missing method field in $json", json.contains("\"method\":\"$method\""))
        }

        val submitJson = encodedFrames.first { it.first == GatewayMethods.PROMPT_SUBMIT }.second
        assertFalse("prompt.submit must omit null attachments: $submitJson", submitJson.contains("attachments"))
        assertFalse("prompt.submit must omit null model_override: $submitJson", submitJson.contains("model_override"))
        assertTrue(submitJson.contains("\"submission_id\":\"sub-uuid-1\""))
        assertTrue(submitJson.contains("\"clarify_batch\":true"))
    }

    @Test
    fun canonicalSessionSnapshotTranscriptAndListResults_decodeCompleteWirePayloads() {
        val listRaw = """
            {
              "scope": "stored",
              "next_cursor": "cur-page-2",
              "sessions": [
                {
                  "session_id": "sess-101",
                  "id": "sess-101",
                  "title": "Wave 2 Architecture",
                  "source": "gui",
                  "started_at": 1797270000.0,
                  "message_count": 12,
                  "running": true,
                  "model": "gemini-4-carbon",
                  "preview": "Build native GenUI boards",
                  "last_reply": "Here is the board ::blocks{id=\"7f3a09bc\"}",
                  "cwd": "/var/home/jason/projects/Hylo",
                  "git_branch": "main",
                  "last_active_at": 1797270500.5,
                  "pinned": true
                }
              ]
            }
        """.trimIndent()
        val listResult = HyloJson.decodeFromString<CanonicalListResult>(listRaw)
        assertEquals("stored", listResult.scope)
        assertEquals("cur-page-2", listResult.nextCursor)
        val row = listResult.sessions.single()
        assertEquals("sess-101", row.sessionId)
        assertTrue(row.running)
        assertEquals(true, row.pinned)
        assertEquals("main", row.gitBranch)

        val snapshotRaw = """
            {
              "session_id": "rt-sess-101",
              "stored_session_id": "sess-101",
              "messages": [],
              "messages_omitted": true,
              "message_count": 12,
              "running": true,
              "authority_epoch": 4,
              "replay_epoch": "rep-ep-9",
              "last_sequence": 88,
              "subscription_id": "sub-77",
              "revision": 5,
              "execution_generation": 11,
              "queue_held": true,
              "pending": [
                {
                  "admission_id": "adm-55",
                  "ref": {"profile_id": "coder", "session_id": "sess-101"},
                  "sequence": 89,
                  "status": "queued",
                  "outcome": null,
                  "authority_epoch": 4,
                  "execution_generation": 11,
                  "input_id": "in-1",
                  "text": "Follow up after compile",
                  "controls": ["steer", "replace"],
                  "steering": false
                }
              ],
              "prompts": [],
              "info": {
                "desktop_protocol": "hermes-gateway-v1",
                "source": "gui",
                "model": "gemini-4-carbon",
                "profile_name": "coder",
                "title": "Wave 2 Architecture",
                "usage": {"context_used": 24000, "context_max": 200000, "context_percent": 12}
              },
              "open_requests": [
                {
                  "id": "srq-open-1",
                  "method": "approval",
                  "params": {"session_id": "sess-101", "request_id": "ap-1", "command": "rm -rf build", "choices": ["once", "deny"]}
                }
              ]
            }
        """.trimIndent()
        val snapshot = HyloJson.decodeFromString<CanonicalSnapshot>(snapshotRaw)
        assertEquals("rt-sess-101", snapshot.sessionId)
        assertEquals("sess-101", snapshot.storedSessionId)
        assertEquals(true, snapshot.messagesOmitted)
        assertEquals(4L, snapshot.authorityEpoch)
        assertEquals("rep-ep-9", snapshot.replayEpoch)
        assertEquals(88L, snapshot.lastSequence)
        assertEquals(11L, snapshot.executionGeneration)
        assertEquals(true, snapshot.queueHeld)
        assertEquals(listOf("steer", "replace"), snapshot.pending.single().controls)
        assertEquals(12, snapshot.info.usage?.contextPercent)
        assertEquals("srq-open-1", snapshot.openRequests?.single()?.id)

        val transcriptRaw = """
            {
              "session_id": "sess-101",
              "next_cursor": null,
              "reset": true,
              "rows": [
                {
                  "row_kind": "compaction",
                  "role": "system",
                  "text": "Summarized 40 earlier turns",
                  "compacted_messages": 40,
                  "row_id": 41,
                  "timestamp": 1797270100.0
                },
                {
                  "row_kind": "message",
                  "role": "assistant",
                  "text": "Board ready:\n::blocks{id=\"7f3a09bc\"}",
                  "reasoning": "Selected KPI layout",
                  "row_id": 42,
                  "timestamp": 1797270200.0
                }
              ]
            }
        """.trimIndent()
        val transcript = HyloJson.decodeFromString<StoredTranscriptResult>(transcriptRaw)
        assertTrue(transcript.reset)
        assertNull(transcript.nextCursor)
        assertEquals(2, transcript.rows.size)
        assertEquals("compaction", transcript.rows[0].rowKind)
        assertEquals(40, transcript.rows[0].compactedMessages)
        assertEquals("message", transcript.rows[1].rowKind)
        assertEquals("Selected KPI layout", transcript.rows[1].reasoning)

        val submitReceipt = HyloJson.decodeFromString<PromptSubmitResult>(
            """{"admission_id":"adm-99","ref":{"profile_id":"default","session_id":"sess-101"},"sequence":90,"status":"queued","outcome":null,"authority_epoch":4,"execution_generation":11}""",
        )
        assertEquals("adm-99", submitReceipt.admissionId)
        assertEquals("queued", submitReceipt.status)
        assertEquals(11L, submitReceipt.executionGeneration)

        val voiceStopReceipt = HyloJson.decodeFromString<PromptSubmitResult>("""{"voice_stopped":true}""")
        assertEquals(true, voiceStopReceipt.voiceStopped)

        val attachedImage = HyloJson.decodeFromString<AttachedImageResult>(
            """{"attached":true,"path":"/tmp/img1.jpg","mime":"image/jpeg","width":1024,"height":768}""",
        )
        assertTrue(attachedImage.attached)
        assertEquals("image/jpeg", attachedImage.mime)
    }

    @Test
    fun allWave2GatewayEvents_decodeWithEnvelopeMetadataAndGracefulUnknownFallback() {
        val eventFixtures = listOf(
            "message.start" to """{"turn_id":"turn-1","display_kind":"automation","text":"Running"}""",
            "message.delta" to """{"text":"Hello ","turn_id":"turn-1","segment":0,"offset":0}""",
            "message.delta" to """{"text":null,"turn_id":"turn-1","segment":0}""",
            "message.interim" to """{"text":"Checking files...","already_streamed":true,"turn_id":"turn-1","segment":0}""",
            "reasoning.delta" to """{"text":"Thinking step 1","verbose":true}""",
            "reasoning.available" to """{"text":"Full reasoning block"}""",
            "thinking.delta" to """{"text":"Legacy thinking chunk"}""",
            "tool.generating" to """{"name":"show_blocks"}""",
            "tool.start" to """{"tool_id":"tc-1","name":"show_blocks","preview":"Drawing KPIs","labels":[{"kind":"tool","app":"GenUI","action":"Draw","emoji":"📊","text":"Draw blocks","name":"show_blocks"}]}""",
            "tool.progress" to """{"tool_id":"tc-1","name":"show_blocks","progress":1.0,"total":2.0,"percent":50,"message":"Halfway"}""",
            "tool.complete" to """{"tool_id":"tc-1","name":"show_blocks","duration_s":0.42,"summary":"Board 7f3a09bc saved"}""",
            "message.complete" to """{"text":"Done\n::blocks{id=\"7f3a09bc\"}","status":"complete","response_reused":false,"usage":{"input":100,"output":50,"context_percent":18},"persisted_turn":{"row_ids":[10,11],"complete":true,"submission_id":"sub-uuid-1"}}""",
            "session.title" to """{"session_id":"sess-1","title":"Sprint Review"}""",
            "session.usage" to """{"context_tokens":32000,"context_length":200000,"model":"gemini-4-carbon","usage":{"context_percent":16}}""",
            "status.update" to """{"kind":"compacting","text":"Compressing context..."}""",
            "plugin.card" to """{"plugin_id":"hermes-genui","card_id":"c-1","text":"::blocks{id=\"7f3a09bc\"}","directive":{"name":"blocks","attrs":{"id":"7f3a09bc"}}}""",
            "request.cancel" to """{"id":"srq-5","method":"approval","reason":"interrupted"}""",
            "sessions.changed" to """{"profiles":["default","coder"],"full_refresh":false,"changes":[{"profile":"coder","seq":7,"session_ids":["sess-1"]}]}""",
            "error" to """{"message":"Rate limit hit","code":"rate_limit","error_surface":{"layer":"provider","code":"429","retryable":true}}""",
            "notice" to """{"message":"Capabilities refreshed"}""",
            "unrecognized.wave5.event" to """{"hello":"future"}""",
        )

        val decoded = eventFixtures.map { (type, payloadJson) ->
            val frameJson = """
                {
                  "jsonrpc": "2.0",
                  "method": "event",
                  "params": {
                    "type": "$type",
                    "session_id": "sess-1",
                    "seq": 42,
                    "replay_epoch": "rep-1",
                    "authority_epoch": 3,
                    "execution_generation": 9,
                    "admission_id": "adm-1",
                    "payload": $payloadJson
                  }
                }
            """.trimIndent()
            parseIncomingRpcFrame(frameJson) as IncomingRpcFrame.EventNotification
        }

        assertEquals("sess-1", decoded[0].sessionId)
        assertEquals(42L, decoded[0].seq)
        assertEquals("rep-1", decoded[0].replayEpoch)
        assertEquals(3L, decoded[0].authorityEpoch)
        assertEquals(9L, decoded[0].executionGeneration)
        assertEquals("adm-1", decoded[0].admissionId)

        assertTrue(decoded[0].event is GatewayEvent.MessageStart)
        assertEquals("turn-1", (decoded[0].event as GatewayEvent.MessageStart).payload.turnId)

        val deltaChunk = (decoded[1].event as GatewayEvent.MessageDelta).payload
        assertEquals("Hello ", deltaChunk.text)
        assertEquals(0, deltaChunk.segment)
        assertEquals(0, deltaChunk.offset)

        val deltaSeal = (decoded[2].event as GatewayEvent.MessageDelta).payload
        assertNull(deltaSeal.text)
        assertEquals(0, deltaSeal.segment)

        assertTrue(decoded[3].event is GatewayEvent.MessageInterim)
        assertTrue(decoded[4].event is GatewayEvent.ReasoningDelta)
        assertTrue(decoded[5].event is GatewayEvent.ReasoningAvailable)
        assertTrue(decoded[6].event is GatewayEvent.ThinkingDelta)
        assertTrue(decoded[7].event is GatewayEvent.ToolGenerating)
        assertTrue(decoded[8].event is GatewayEvent.ToolStart)
        assertTrue(decoded[9].event is GatewayEvent.ToolProgress)
        assertTrue(decoded[10].event is GatewayEvent.ToolComplete)

        val complete = (decoded[11].event as GatewayEvent.MessageComplete).payload
        assertTrue(complete.text.contains("::blocks{id=\"7f3a09bc\"}"))
        assertEquals("complete", complete.status)
        assertEquals("sub-uuid-1", complete.persistedTurn?.submissionId)

        assertTrue(decoded[12].event is GatewayEvent.SessionTitle)
        assertTrue(decoded[13].event is GatewayEvent.SessionUsage)
        assertTrue(decoded[14].event is GatewayEvent.StatusUpdate)

        val pluginCard = (decoded[15].event as GatewayEvent.PluginCard).payload
        assertEquals("blocks", pluginCard.directive?.name)
        assertEquals("7f3a09bc", pluginCard.directive?.attrs?.get("id"))

        val cancel = (decoded[16].event as GatewayEvent.RequestCancel).payload
        assertEquals("srq-5", cancel.id)

        assertTrue(decoded[17].event is GatewayEvent.SessionsChanged)
        assertTrue(decoded[18].event is GatewayEvent.Error)
        assertTrue(decoded[19].event is GatewayEvent.Notice)
        assertTrue(decoded[20].event is GatewayEvent.Unknown)

        // Also verify non-string structured text on message.complete does not crash
        val structuredComplete = decodeGatewayEvent(
            "message.complete",
            HyloJson.parseToJsonElement("""{"text":[{"type":"text","text":"part"}],"status":"complete"}"""),
        )
        assertTrue(structuredComplete is GatewayEvent.MessageComplete)
    }

    @Test
    fun serverRequestsAndSensitivePayloads_decodeAllVariantsAndRedactSecretsInToString() {
        val approvalPayload = decodeServerRequestPayload(
            method = "approval",
            params = HyloJson.parseToJsonElement(
                """{"session_id":"s-1","request_id":"ap-9","kind":"network","host":"api.github.com","risk":"Outbound HTTPS","choices":["once","session","always","deny"]}""",
            ).jsonObject,
        )
        assertTrue(approvalPayload is ServerRequestPayload.Approval)
        val approval = (approvalPayload as ServerRequestPayload.Approval).params
        assertEquals(ApprovalKind.NETWORK, approval.kind)
        assertEquals("api.github.com", approval.host)
        assertTrue(approval.hasRequiredTarget())
        assertEquals(
            listOf(ApprovalChoice.ONCE, ApprovalChoice.SESSION, ApprovalChoice.ALWAYS, ApprovalChoice.DENY),
            approval.choices,
        )

        val invalidAccessApproval = decodeServerRequestPayload(
            method = "approval",
            params = HyloJson.parseToJsonElement(
                """{"session_id":"s-1","request_id":"ap-bad","kind":"access","choices":["once","deny"]}""",
            ).jsonObject,
        ) as ServerRequestPayload.Approval
        assertFalse(invalidAccessApproval.params.hasRequiredTarget())

        val clarify = decodeServerRequestPayload(
            method = "clarify",
            params = HyloJson.parseToJsonElement(
                """{"session_id":"s-1","questions":[{"qid":"q1","question":"Target SDK?","choices":["35","36"],"multi_select":false}]}""",
            ).jsonObject,
        )
        assertTrue(clarify is ServerRequestPayload.Clarify)
        assertEquals("q1", (clarify as ServerRequestPayload.Clarify).params.questions.single().qid)

        val sudo = decodeServerRequestPayload(
            method = "sudo",
            params = HyloJson.parseToJsonElement("""{"session_id":"s-1","command":"systemctl restart gateway"}""").jsonObject,
        )
        assertTrue(sudo is ServerRequestPayload.Sudo)

        val secret = decodeServerRequestPayload(
            method = "secret",
            params = HyloJson.parseToJsonElement("""{"session_id":"s-1","env_var":"OPENAI_API_KEY","prompt":"Enter API key"}""").jsonObject,
        )
        assertTrue(secret is ServerRequestPayload.Secret)

        val vaultCode = decodeServerRequestPayload(
            method = "vault.code",
            params = HyloJson.parseToJsonElement("""{"session_id":"s-1","site":"github.com","hint":"Authenticator 6-digit"}""").jsonObject,
        )
        assertTrue(vaultCode is ServerRequestPayload.VaultCode)

        val vaultUnlock = decodeServerRequestPayload(
            method = "vault.unlock_prompt",
            params = HyloJson.parseToJsonElement("""{"session_id":"s-1","backend":"bitwarden","display_name":"Bitwarden"}""").jsonObject,
        )
        assertTrue(vaultUnlock is ServerRequestPayload.VaultUnlock)

        val vaultSaveLogin = decodeServerRequestPayload(
            method = "vault.save_login",
            params = HyloJson.parseToJsonElement("""{"session_id":"s-1","origin":"https://snakepit.us","site":"snakepit.us"}""").jsonObject,
        )
        assertTrue(vaultSaveLogin is ServerRequestPayload.VaultSaveLogin)

        val browserHandoff = decodeServerRequestPayload(
            method = "browser.handoff",
            params = HyloJson.parseToJsonElement(
                """{"session_id":"s-1","browser_session_id":"profile-research","profile":"research","reason":"SSO required","category":"auth","url":"https://portal.example.com/login","origin":"https://portal.example.com","viewport_width":1280,"viewport_height":800,"expires_at_epoch_s":1797425500}""",
            ).jsonObject,
        )
        assertTrue(browserHandoff is ServerRequestPayload.BrowserHandoff)
        val handoffPayload = browserHandoff as ServerRequestPayload.BrowserHandoff
        assertEquals("profile-research", handoffPayload.params.browserSessionId)
        assertEquals("https://portal.example.com", handoffPayload.params.displayOrigin)
        assertTrue(ServerRequestMethods.BROWSER_HANDOFF in ServerRequestMethods.SUPPORTED_SERVER_REQUEST_METHODS)

        val handoffResultJson = HyloJson.encodeToString(
            BrowserHandoffResult(outcome = BrowserHandoffResult.OUTCOME_COMPLETED, saveToVault = false),
        )
        assertTrue(handoffResultJson.contains("\"outcome\":\"completed\""))

        val sensitiveInput = "MySuperSecretPass123!"
        val textFrame = BrowserStreamText(value = sensitiveInput)
        assertTrue(textFrame.toString().contains("[REDACTED]"))
        assertFalse(textFrame.toString().contains(sensitiveInput))

        for (unsupportedMethod in listOf("window.read", "preview.act", "device.exec", "terminal.read", "tour", "setup_beat", "theme.pick")) {
            val unsupported = decodeServerRequestPayload(
                method = unsupportedMethod,
                params = HyloJson.parseToJsonElement("""{"session_id":"s-1"}""").jsonObject,
            )
            assertTrue("Expected Unsupported for $unsupportedMethod, got $unsupported", unsupported is ServerRequestPayload.Unsupported)
        }

        // Strict redaction checks
        val rawBase64 = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII="
        val imageParams = ImageAttachBytesParams(
            sessionId = "s-1",
            contentBase64 = rawBase64,
            data = rawBase64,
            filename = "shot.png",
        )
        val imageToString = imageParams.toString()
        assertTrue(imageToString.contains("[REDACTED]"))
        assertFalse(imageToString.contains(rawBase64))

        val secretAnswer = "super_secret_sudo_pw_42!"
        val valueResult = ValueResult(value = secretAnswer)
        assertTrue(valueResult.toString().contains("[REDACTED]"))
        assertFalse(valueResult.toString().contains(secretAnswer))

        val rawLoginUser = "jason@snakepit.us"
        val rawLoginPass = "vault_master_pw_999!"
        val loginAnswer = VaultSaveLoginAnswer(identifier = rawLoginUser, password = rawLoginPass)
        val loginStr = loginAnswer.toString()
        assertTrue(loginStr.contains("[REDACTED]"))
        assertFalse(loginStr.contains(rawLoginUser))
        assertFalse(loginStr.contains(rawLoginPass))

        val wrappedLoginResult = loginAnswer.toValueResult()
        assertTrue(wrappedLoginResult.toString().contains("[REDACTED]"))
        assertFalse(wrappedLoginResult.toString().contains(rawLoginPass))
        val decodedInner = HyloJson.parseToJsonElement(wrappedLoginResult.value).jsonObject
        assertEquals(rawLoginUser, decodedInner["identifier"]?.jsonPrimitive?.content)
        assertEquals(rawLoginPass, decodedInner["password"]?.jsonPrimitive?.content)
    }

    @Test
    fun genUiRestDtos_decodeBoardStateVersionsAndMarkdownTolerantly() {
        val boardRaw = """
            {
              "blocks": [
                {"type": "heading", "text": "Q4 Sprint"},
                {"type": "checklist", "items": ["Protocol", "Room v2", "Network"]}
              ],
              "version": 3,
              "updated_at": "2026-12-14T15:00:00+00:00",
              "align": "left",
              "text_align": "left",
              "links": [
                {"id": "7f3a09bc", "note": "vs Q3 baseline"},
                "a1b2c3d4"
              ],
              "follow_ups": [
                {"label": "Drill down", "run": "Show latency breakdown"},
                {"text": "Export", "ask": "Summarize Q4 board"}
              ]
            }
        """.trimIndent()
        val board = HyloJson.decodeFromString<GenUiBoardResponse>(boardRaw)
        assertEquals(2, board.blocks.size)
        assertEquals(3, board.version)
        assertEquals("2026-12-14T15:00:00+00:00", board.updatedAt)
        assertEquals(2, board.links?.size)
        assertEquals("7f3a09bc", board.links?.get(0)?.id)
        assertEquals("vs Q3 baseline", board.links?.get(0)?.note)
        assertEquals("a1b2c3d4", board.links?.get(1)?.id)
        assertNull(board.links?.get(1)?.note)
        assertEquals(2, board.followUps?.size)
        assertEquals("Drill down", board.followUps?.get(0)?.label)
        assertEquals("Show latency breakdown", board.followUps?.get(0)?.run)
        assertEquals("Export", board.followUps?.get(1)?.label)
        assertEquals("Summarize Q4 board", board.followUps?.get(1)?.run)

        val emptyState = HyloJson.decodeFromString<GenUiBoardStatePayload>("{}")
        assertTrue(emptyState.state.isEmpty())

        val populatedState = GenUiBoardStatePayload(
            state = buildJsonObject {
                put("0", buildJsonArray { add(JsonPrimitive(0)); add(JsonPrimitive(2)) })
            },
        )
        val encodedState = HyloJson.encodeToString(populatedState)
        assertEquals("""{"state":{"0":[0,2]}}""", encodedState)
        val decodedState = HyloJson.decodeFromString<GenUiBoardStatePayload>(encodedState)
        assertEquals(listOf(0, 2), decodedState.state["0"]?.jsonArray?.map { it.jsonPrimitive.int })

        val versions = HyloJson.decodeFromString<GenUiVersionsResponse>(
            """
            {
              "versions": [
                {"version": 2, "updated_at": "2026-12-14T15:00:00+00:00", "saved_at": null, "current": true},
                {"version": 1, "updated_at": null, "saved_at": "2026-12-14T14:40:00+00:00", "current": false}
              ]
            }
            """.trimIndent(),
        )
        assertEquals(2, versions.versions.size)
        assertTrue(versions.versions[0].current)
        assertEquals(1, versions.versions[1].version)
        assertNotNull(versions.versions[1].savedAt)

        val md = HyloJson.decodeFromString<GenUiMarkdownResponse>("""{"markdown":"# Q4 Sprint\n- [x] Protocol"}""")
        assertTrue(md.markdown.startsWith("# Q4 Sprint"))
    }

    @Test
    fun powerFeatureContracts_reasoningLadderCapabilitiesSideAgentsAndContextBreakdown() {
        assertFalse("Hermes has no auto effort token", "auto" in ReasoningEffortLadder.FULL_LADDER)
        assertNull(ReasoningEffortLadder.availableLevelsFor(ModelCapabilities(reasoning = false)))
        val restricted = ReasoningEffortLadder.availableLevelsFor(
            ModelCapabilities(
                reasoning = true,
                canDisableReasoning = false,
                reasoningEfforts = listOf("none", "low", "high"),
            ),
        )
        assertEquals(listOf("low", "high"), restricted)
        assertEquals("", ReasoningEffortLadder.normalizeForDisplay(null))
        assertEquals("", ReasoningEffortLadder.normalizeForDisplay("default"))
        assertEquals("Default", ReasoningEffortLadder.shortLabel(""))
        assertEquals("High (Medium)", ReasoningEffortLadder.badgeLabel("high", "medium"))

        val providerJson = """
            {
              "slug": "anthropic",
              "name": "Anthropic",
              "models": ["claude-opus-4-6"],
              "capabilities": {
                "claude-opus-4-6": {
                  "reasoning": true,
                  "can_disable_reasoning": false,
                  "reasoning_efforts": ["low", "medium", "high"],
                  "context_window": 200000
                }
              }
            }
        """.trimIndent()
        val provider = HyloJson.decodeFromString<ModelOptionProvider>(providerJson)
        val caps = provider.capabilities["claude-opus-4-6"]
        assertNotNull(caps)
        assertEquals(false, caps?.canDisableReasoning)
        assertEquals(listOf("low", "medium", "high"), caps?.reasoningEfforts)
        assertEquals(200_000L, caps?.contextWindow)

        val btwEvent = decodeGatewayEvent(
            GatewayEvent.EVENT_BTW_COMPLETE,
            buildJsonObject {
                put("task_id", "btw-1")
                put("question", "What changed?")
                put("text", "Added reasoning effort chips.")
            },
        )
        assertTrue(btwEvent is GatewayEvent.BtwComplete)
        assertEquals("btw-1", (btwEvent as GatewayEvent.BtwComplete).payload.taskId)
        assertEquals("What changed?", btwEvent.payload.question)

        val bgEvent = decodeGatewayEvent(
            GatewayEvent.EVENT_BACKGROUND_COMPLETE,
            buildJsonObject {
                put("task_id", "bg-9")
                put("text", "Indexing finished")
            },
        )
        assertTrue(bgEvent is GatewayEvent.BackgroundComplete)
        assertEquals("bg-9", (bgEvent as GatewayEvent.BackgroundComplete).payload.taskId)

        val breakdown = HyloJson.decodeFromString<SessionContextBreakdownResult>(
            """{"categories":[{"id":"sys","label":"System","color":"#6246EA","tokens":1200}],"context_max":128000,"context_percent":12,"context_used":15360,"estimated_total":15360,"model":"claude-opus-4-6","context_files":[]}""",
        )
        assertEquals(12, breakdown.contextPercent)
        assertEquals("System", breakdown.categories.single().label)

        val slashResult = HyloJson.decodeFromString<CompleteSlashResult>(
            """{"items":[{"text":"/btw","display":"/btw <question>","meta":"Side question","kind":"command"}],"replace_from":0}""",
        )
        assertEquals("/btw", slashResult.items.single().text)

        val rollbackList = HyloJson.decodeFromString<RollbackListResult>(
            """{"enabled":true,"checkpoints":[{"hash":"abc123","timestamp":"2026-12-15T01:00:00Z","message":"Before edit"}]}""",
        )
        assertTrue(rollbackList.enabled)
        assertEquals("abc123", rollbackList.checkpoints.single().hash)

        val exported = HyloJson.decodeFromString<SessionExportResult>(
            """{"format":"markdown","filename":"chat.md","content":"# Chat"}""",
        )
        assertEquals("chat.md", exported.filename)
    }

    @Test
    fun canonicalApprovalAndClarifyEvents_decodeAndProjectToSharedPayloadsAndRespondParams() {
        val approvalFrame = parseIncomingRpcFrame(
            """
            {
              "jsonrpc": "2.0",
              "method": "event",
              "params": {
                "type": "approval.request",
                "session_id": "sess-9",
                "seq": 21,
                "execution_generation": 4,
                "payload": {
                  "kind": "approval",
                  "prompt_id": "ap-canonical-1",
                  "execution_generation": 4,
                  "command": "rm -rf /tmp/demo",
                  "description": "Recursive deletion",
                  "choices": ["once", "deny", "session", "always"],
                  "timeout_s": 300
                }
              }
            }
            """.trimIndent(),
        ) as IncomingRpcFrame.EventNotification

        assertTrue(approvalFrame.event is GatewayEvent.ApprovalRequest)
        val approvalPrompt = (approvalFrame.event as GatewayEvent.ApprovalRequest).payload
        assertEquals("ap-canonical-1", approvalPrompt.resolvedPromptId())
        assertEquals(4L, approvalPrompt.executionGeneration)
        val projectedApproval = approvalPrompt.toServerRequestPayload(sessionId = "sess-9")
        assertTrue(projectedApproval is ServerRequestPayload.Approval)
        val approvalParams = (projectedApproval as ServerRequestPayload.Approval).params
        assertEquals("sess-9", approvalParams.sessionId)
        assertEquals("ap-canonical-1", approvalParams.requestId)
        assertEquals(ApprovalKind.COMMAND, approvalParams.kind)
        assertEquals("rm -rf /tmp/demo", approvalParams.command)
        assertEquals("Recursive deletion", approvalParams.description)
        assertEquals(
            listOf(ApprovalChoice.ONCE, ApprovalChoice.SESSION, ApprovalChoice.ALWAYS, ApprovalChoice.DENY),
            approvalParams.choices,
        )
        assertEquals(true, approvalParams.allowSession)
        assertEquals(true, approvalParams.allowPermanent)

        // Restricted choices + edit approval payload
        val editPrompt = HyloJson.decodeFromString<CanonicalPendingPrompt>(
            """{"kind":"approval","prompt_id":"ap-edit-2","execution_generation":5,"command":"","description":"Apply file patch","choices":["once","deny"],"edit":{"tool_name":"write_file","path":"/tmp/hello.kt"}}""",
        )
        val projectedEdit = editPrompt.toServerRequestPayload(sessionId = "sess-9") as ServerRequestPayload.Approval
        assertEquals("write_file: /tmp/hello.kt", projectedEdit.params.command)
        assertEquals("write_file", projectedEdit.params.toolName)
        assertEquals(listOf(ApprovalChoice.ONCE, ApprovalChoice.DENY), projectedEdit.params.choices)
        assertEquals(false, projectedEdit.params.allowSession)
        assertEquals(false, projectedEdit.params.allowPermanent)

        // Clarify event projection
        val clarifyFrame = parseIncomingRpcFrame(
            """
            {
              "jsonrpc": "2.0",
              "method": "event",
              "params": {
                "type": "clarify.request",
                "session_id": "sess-9",
                "seq": 22,
                "execution_generation": 4,
                "payload": {
                  "kind": "clarify",
                  "prompt_id": "cl-1",
                  "execution_generation": 4,
                  "question": "Which target?",
                  "choices": ["Android", "Desktop"],
                  "multi_select": false
                }
              }
            }
            """.trimIndent(),
        ) as IncomingRpcFrame.EventNotification
        assertTrue(clarifyFrame.event is GatewayEvent.ClarifyRequest)
        val projectedClarify = (clarifyFrame.event as GatewayEvent.ClarifyRequest)
            .payload
            .toServerRequestPayload(sessionId = "sess-9") as ServerRequestPayload.Clarify
        assertEquals(1, projectedClarify.params.questions.size)
        assertEquals("cl-1", projectedClarify.params.questions.single().qid)
        assertEquals("Which target?", projectedClarify.params.questions.single().question)
        assertEquals(listOf("Android", "Desktop"), projectedClarify.params.questions.single().choices)

        // Settled events
        val settledApproval = decodeGatewayEvent(
            GatewayEvent.EVENT_APPROVAL_SETTLED,
            buildJsonObject {
                put("prompt_id", "ap-canonical-1")
                put("execution_generation", 4)
            },
        )
        assertTrue(settledApproval is GatewayEvent.ApprovalSettled)
        assertEquals("ap-canonical-1", (settledApproval as GatewayEvent.ApprovalSettled).payload.promptId)

        val settledClarify = decodeGatewayEvent(
            GatewayEvent.EVENT_CLARIFY_SETTLED,
            buildJsonObject {
                put("prompt_id", "cl-1")
                put("execution_generation", 4)
            },
        )
        assertTrue(settledClarify is GatewayEvent.ClarifySettled)
        assertEquals("cl-1", (settledClarify as GatewayEvent.ClarifySettled).payload.promptId)

        // Canonical respond params exact wire key set (omits null profile via explicitNulls=false)
        val respondApprovalJson = HyloJson.encodeToJsonElement(
            CanonicalApprovalRespondParams.serializer(),
            CanonicalApprovalRespondParams(
                sessionId = "sess-9",
                executionGeneration = 4L,
                promptId = "ap-canonical-1",
                choice = "once",
            ),
        ).jsonObject
        assertEquals(
            setOf("session_id", "execution_generation", "prompt_id", "choice"),
            respondApprovalJson.keys,
        )

        val respondClarifyJson = HyloJson.encodeToJsonElement(
            CanonicalClarifyRespondParams.serializer(),
            CanonicalClarifyRespondParams(
                sessionId = "sess-9",
                executionGeneration = 4L,
                promptId = "cl-1",
                answer = "Android",
                profile = "research",
            ),
        ).jsonObject
        assertEquals(
            setOf("session_id", "execution_generation", "prompt_id", "answer", "profile"),
            respondClarifyJson.keys,
        )
    }

    @Test
    fun canonicalPendingPrompt_projectsScheduleAndScheduleEditApprovals() {
        val schedulePrompt = HyloJson.decodeFromString<CanonicalPendingPrompt>(
            """{"kind":"schedule","prompt_id":"sch-1","execution_generation":2,"label":"Weekday brief","description":"Create 9am digest","choices":["once","deny"]}""",
        )
        val projectedSchedule = schedulePrompt.toServerRequestPayload(sessionId = "sess-s") as ServerRequestPayload.Approval
        assertEquals(ApprovalKind.SCHEDULE, projectedSchedule.params.kind)
        assertEquals("Weekday brief", projectedSchedule.params.command)
        assertTrue(projectedSchedule.params.hasRequiredTarget())

        val editSchedulePrompt = HyloJson.decodeFromString<CanonicalPendingPrompt>(
            """{"kind":"schedule_edit","prompt_id":"sch-2","execution_generation":3,"description":"Move digest to 10am","choices":["once","deny"]}""",
        )
        val projectedEdit = editSchedulePrompt.toServerRequestPayload(sessionId = "sess-s") as ServerRequestPayload.Approval
        assertEquals(ApprovalKind.SCHEDULE_EDIT, projectedEdit.params.kind)
        assertEquals("Move digest to 10am", projectedEdit.params.command)
        assertTrue(projectedEdit.params.hasRequiredTarget())
        assertEquals(4404, JsonRpcErrorCodes.NOT_SHOWN)
    }
}
