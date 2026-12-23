package app.pixelmark.hylo.ui.chat

import kotlinx.coroutines.CancellationException
import app.pixelmark.hylo.core.database.dao.AgentProfileDao
import app.pixelmark.hylo.core.database.dao.MachineDao
import app.pixelmark.hylo.core.database.dao.SessionSummaryDao
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.SessionSummaryEntity
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.sendRpc
import app.pixelmark.hylo.core.protocol.CanonicalClientIdentity
import app.pixelmark.hylo.core.protocol.CanonicalCreateParams
import app.pixelmark.hylo.core.protocol.CanonicalSnapshot
import app.pixelmark.hylo.core.protocol.GatewayMethods
import app.pixelmark.hylo.core.protocol.ProfileCanonicalSession
import app.pixelmark.hylo.core.protocol.ProfilesListParams
import app.pixelmark.hylo.core.protocol.ProfilesListResult
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToLong

data class TeammateThreadTarget(
    val machineId: String,
    val profileName: String,
    val sessionId: String,
    val title: String,
    val model: String,
)

/**
 * Resolves or creates a profile's canonical persistent DM thread across Chats Hub,
 * Agent Switcher, and Agents Studio (Teammate Mode Phase 1).
 *
 * Resolution order:
 * 1. Explicit [knownCanonical] (e.g. fresh in-memory `profiles.list` descriptor)
 * 2. Cached Room [AgentProfileEntity.canonicalSessionId]
 * 3. Live `profiles.list(include_sessions = true)` refresh (preventing duplicate Bot Chats)
 * 4. `session.create(profile, source = "gui", title = botTitle || "Bot Chat")` + Room persistence
 */
@Singleton
class CanonicalTeammateCoordinator private constructor(
    private val machineDao: MachineDao,
    private val agentProfileDao: AgentProfileDao,
    private val gatewaySessionEngine: GatewaySessionEngine,
    private val sessionSummaryDao: SessionSummaryDao?,
    @Suppress("UNUSED_PARAMETER") unusedConstructorTag: Boolean,
) {

    @Inject
    constructor(
        machineDao: MachineDao,
        agentProfileDao: AgentProfileDao,
        gatewaySessionEngine: GatewaySessionEngine,
        sessionSummaryDao: SessionSummaryDao,
    ) : this(
        machineDao = machineDao,
        agentProfileDao = agentProfileDao,
        gatewaySessionEngine = gatewaySessionEngine,
        sessionSummaryDao = sessionSummaryDao,
        unusedConstructorTag = false,
    )

    internal constructor(
        machineDao: MachineDao,
        agentProfileDao: AgentProfileDao,
        gatewaySessionEngine: GatewaySessionEngine,
    ) : this(
        machineDao = machineDao,
        agentProfileDao = agentProfileDao,
        gatewaySessionEngine = gatewaySessionEngine,
        sessionSummaryDao = null,
        unusedConstructorTag = true,
    )

    suspend fun resolveOrCreateCanonicalThread(
        machineId: String,
        profile: AgentProfileEntity,
        knownCanonical: ProfileCanonicalSession? = null,
    ): TeammateThreadTarget {
        val defaultTitle = profile.botTitle?.trim()?.takeIf { it.isNotEmpty() }
            ?: profile.canonicalSessionTitle?.trim()?.takeIf { it.isNotEmpty() }
            ?: DEFAULT_CANONICAL_TITLE

        val fromKnown = knownCanonical?.resolvedId?.trim()?.takeIf { it.isNotEmpty() }
            ?: knownCanonical?.id?.trim()?.takeIf { it.isNotEmpty() }
        if (fromKnown != null) {
            val resolvedTitle = knownCanonical?.title?.trim()?.takeIf { it.isNotEmpty() } ?: defaultTitle
            val knownLastActiveMs = (knownCanonical?.lastActive ?: knownCanonical?.startedAt)
                ?.let { (it * 1_000.0).roundToLong() }
            agentProfileDao.updateCanonicalSession(
                machineId = machineId,
                profileName = profile.profileName,
                sessionId = fromKnown,
                title = resolvedTitle,
                lastActiveMs = knownLastActiveMs ?: profile.canonicalSessionLastActiveMs,
            )
            ensureSessionSummaryPresent(
                machineId = machineId,
                profileName = profile.profileName,
                sessionId = fromKnown,
                title = resolvedTitle,
                model = profile.modelName,
                preview = knownCanonical?.preview.orEmpty(),
                messageCount = knownCanonical?.messageCount ?: 0,
                lastActiveAtEpochMs = knownLastActiveMs ?: profile.canonicalSessionLastActiveMs,
                forceUpsert = false,
            )
            machineDao.updateActiveProfile(machineId, profile.profileName)
            return TeammateThreadTarget(
                machineId = machineId,
                profileName = profile.profileName,
                sessionId = fromKnown,
                title = resolvedTitle,
                model = profile.modelName,
            )
        }

        val cachedFromParam = profile.canonicalSessionId?.trim()?.takeIf { it.isNotEmpty() }
        val cachedFromDb = cachedFromParam ?: agentProfileDao
            .getProfile(machineId, profile.profileName)
            ?.canonicalSessionId
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

        if (cachedFromDb != null) {
            ensureSessionSummaryPresent(
                machineId = machineId,
                profileName = profile.profileName,
                sessionId = cachedFromDb,
                title = defaultTitle,
                model = profile.modelName,
                lastActiveAtEpochMs = profile.canonicalSessionLastActiveMs,
                forceUpsert = false,
            )
            machineDao.updateActiveProfile(machineId, profile.profileName)
            return TeammateThreadTarget(
                machineId = machineId,
                profileName = profile.profileName,
                sessionId = cachedFromDb,
                title = defaultTitle,
                model = profile.modelName,
            )
        }

        // Before spawning a brand-new canonical thread, ask the host for fresh canonical sessions
        // so we never create duplicate Bot Chats for a profile that already has one.
        if (gatewaySessionEngine.connectionState.value is ConnectionStatus.Connected) {
            val refreshed = try {
                gatewaySessionEngine.sendRpc<ProfilesListParams, ProfilesListResult>(
                    machineId = machineId,
                    method = GatewayMethods.PROFILES_LIST,
                    params = ProfilesListParams(includeSessions = true),
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                null
            }
            if (refreshed != null && refreshed.profiles.isNotEmpty()) {
                agentProfileDao.syncDescriptorsForMachine(
                    machineId = machineId,
                    descriptors = refreshed.profiles,
                )
                val matchedDesc = refreshed.profiles.firstOrNull { it.name == profile.profileName }
                val matchedId = matchedDesc?.canonicalSession?.resolvedId?.trim()?.takeIf { it.isNotEmpty() }
                    ?: matchedDesc?.canonicalSession?.id?.trim()?.takeIf { it.isNotEmpty() }
                if (matchedId != null) {
                    val matchedTitle = matchedDesc?.canonicalSession?.title?.trim()?.takeIf { it.isNotEmpty() }
                        ?: matchedDesc?.botTitle?.trim()?.takeIf { it.isNotEmpty() }
                        ?: defaultTitle
                    val resolvedModel = matchedDesc?.model?.takeIf { it.isNotBlank() } ?: profile.modelName
                    val matchedLastActiveMs = (matchedDesc?.canonicalSession?.lastActive
                        ?: matchedDesc?.canonicalSession?.startedAt)
                        ?.let { (it * 1_000.0).roundToLong() }
                    ensureSessionSummaryPresent(
                        machineId = machineId,
                        profileName = profile.profileName,
                        sessionId = matchedId,
                        title = matchedTitle,
                        model = resolvedModel,
                        preview = matchedDesc?.canonicalSession?.preview.orEmpty(),
                        messageCount = matchedDesc?.canonicalSession?.messageCount ?: 0,
                        lastActiveAtEpochMs = matchedLastActiveMs ?: profile.canonicalSessionLastActiveMs,
                        forceUpsert = false,
                    )
                    machineDao.updateActiveProfile(machineId, profile.profileName)
                    return TeammateThreadTarget(
                        machineId = machineId,
                        profileName = profile.profileName,
                        sessionId = matchedId,
                        title = matchedTitle,
                        model = resolvedModel,
                    )
                }
            }
        }

        val created = gatewaySessionEngine.sendRpc<CanonicalCreateParams, CanonicalSnapshot>(
            machineId = machineId,
            method = GatewayMethods.SESSION_CREATE,
            params = CanonicalCreateParams(
                profile = profile.profileName,
                requestId = UUID.randomUUID().toString(),
                source = CanonicalCreateParams.DEFAULT_DRAWING_SOURCE,
                title = defaultTitle,
                client = CanonicalClientIdentity.hylo(),
            ),
        )
        val canonicalSessionId = created.storedSessionId.trim().takeIf { it.isNotEmpty() } ?: created.sessionId
        val createdTitle = created.info.title?.trim()?.takeIf { it.isNotEmpty() } ?: defaultTitle
        val createdModel = created.info.model?.takeIf { it.isNotBlank() } ?: profile.modelName
        val createdSource = created.info.source?.trim()?.lowercase()?.takeIf { it.isNotBlank() }
            ?: CanonicalCreateParams.DEFAULT_DRAWING_SOURCE
        val nowMs = System.currentTimeMillis()
        agentProfileDao.updateCanonicalSession(
            machineId = machineId,
            profileName = profile.profileName,
            sessionId = canonicalSessionId,
            title = createdTitle,
            lastActiveMs = nowMs,
            updatedAtEpochMs = nowMs,
        )
        ensureSessionSummaryPresent(
            machineId = machineId,
            profileName = profile.profileName,
            sessionId = canonicalSessionId,
            title = createdTitle,
            model = createdModel,
            source = createdSource,
            gitBranch = created.info.branch,
            cwd = created.info.cwd,
            messageCount = created.messageCount,
            isRunning = created.running,
            lastActiveAtEpochMs = nowMs,
            forceUpsert = true,
        )
        machineDao.updateActiveProfile(machineId, profile.profileName)
        return TeammateThreadTarget(
            machineId = machineId,
            profileName = profile.profileName,
            sessionId = canonicalSessionId,
            title = createdTitle,
            model = createdModel,
        )
    }

    private suspend fun ensureSessionSummaryPresent(
        machineId: String,
        profileName: String,
        sessionId: String,
        title: String,
        model: String,
        source: String = CanonicalCreateParams.DEFAULT_DRAWING_SOURCE,
        preview: String = "",
        gitBranch: String? = null,
        cwd: String? = null,
        messageCount: Int = 0,
        isRunning: Boolean = false,
        lastActiveAtEpochMs: Long? = null,
        forceUpsert: Boolean = false,
    ) {
        val dao = sessionSummaryDao ?: return
        if (sessionId.isBlank()) return
        val existing = dao.getSession(machineId, profileName, sessionId)
        if (existing != null && !forceUpsert) return
        val nowMs = System.currentTimeMillis()
        val effectiveLastActive = if (forceUpsert) {
            lastActiveAtEpochMs ?: nowMs
        } else {
            lastActiveAtEpochMs ?: existing?.lastActiveAtEpochMs ?: nowMs
        }
        dao.upsert(
            SessionSummaryEntity(
                machineId = machineId,
                profileName = profileName,
                sessionId = sessionId,
                title = title.ifBlank { existing?.title.orEmpty() },
                preview = preview.ifBlank { existing?.preview.orEmpty() },
                lastReply = existing?.lastReply.orEmpty(),
                model = model.ifBlank { existing?.model.orEmpty() },
                source = source.trim().lowercase().takeIf { it.isNotBlank() } ?: existing?.source,
                gitBranch = gitBranch?.takeIf { it.isNotBlank() } ?: existing?.gitBranch,
                cwd = cwd?.takeIf { it.isNotBlank() } ?: existing?.cwd,
                messageCount = maxOf(messageCount, existing?.messageCount ?: 0),
                isRunning = isRunning || (existing?.isRunning == true),
                isPinned = existing?.isPinned == true,
                isArchived = if (forceUpsert) false else existing?.isArchived == true,
                lastActiveAtEpochMs = effectiveLastActive,
                updatedAtEpochMs = nowMs,
                workspace = existing?.workspace,
                lastReadAtEpochMs = existing?.lastReadAtEpochMs ?: effectiveLastActive,
            ),
        )
    }

    companion object {
        const val DEFAULT_CANONICAL_TITLE: String = "Bot Chat"
    }
}
