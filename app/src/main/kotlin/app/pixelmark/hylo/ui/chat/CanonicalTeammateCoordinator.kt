package app.pixelmark.hylo.ui.chat

import kotlinx.coroutines.CancellationException
import app.pixelmark.hylo.core.database.dao.AgentProfileDao
import app.pixelmark.hylo.core.database.dao.MachineDao
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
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
class CanonicalTeammateCoordinator @Inject constructor(
    private val machineDao: MachineDao,
    private val agentProfileDao: AgentProfileDao,
    private val gatewaySessionEngine: GatewaySessionEngine,
) {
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
            agentProfileDao.updateCanonicalSession(
                machineId = machineId,
                profileName = profile.profileName,
                sessionId = fromKnown,
                title = resolvedTitle,
                lastActiveMs = profile.canonicalSessionLastActiveMs,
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
                    machineDao.updateActiveProfile(machineId, profile.profileName)
                    return TeammateThreadTarget(
                        machineId = machineId,
                        profileName = profile.profileName,
                        sessionId = matchedId,
                        title = matchedTitle,
                        model = matchedDesc?.model?.takeIf { it.isNotBlank() } ?: profile.modelName,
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
        val createdTitle = created.info.title?.trim()?.takeIf { it.isNotEmpty() } ?: defaultTitle
        val nowMs = System.currentTimeMillis()
        agentProfileDao.updateCanonicalSession(
            machineId = machineId,
            profileName = profile.profileName,
            sessionId = created.sessionId,
            title = createdTitle,
            lastActiveMs = nowMs,
            updatedAtEpochMs = nowMs,
        )
        machineDao.updateActiveProfile(machineId, profile.profileName)
        return TeammateThreadTarget(
            machineId = machineId,
            profileName = profile.profileName,
            sessionId = created.sessionId,
            title = createdTitle,
            model = created.info.model?.takeIf { it.isNotBlank() } ?: profile.modelName,
        )
    }

    companion object {
        const val DEFAULT_CANONICAL_TITLE: String = "Bot Chat"
    }
}
