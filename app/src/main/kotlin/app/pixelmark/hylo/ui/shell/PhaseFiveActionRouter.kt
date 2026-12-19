package app.pixelmark.hylo.ui.shell

import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.system.intent.HyloSystemAction
import app.pixelmark.hylo.ui.agents.AgentsStudioViewModel
import app.pixelmark.hylo.ui.chat.ChatThreadViewModel
import app.pixelmark.hylo.ui.chat.ChatsHubViewModel
import app.pixelmark.hylo.ui.navigation.TopLevelDestination

/**
 * Routes the signed Phase 5 deep links (`P5-5A` intents, token already verified) to Hylo's
 * ViewModels (`P5-5B`). Returns `true` when the action was handled and should be consumed, `false`
 * when it must stay pending (for example no paired machine yet).
 */
internal fun routePhaseFiveAction(
    action: HyloSystemAction,
    primaryMachineId: String,
    availableProfiles: List<AgentProfileEntity>,
    deck: StudioDeckViewModel,
    chatsHub: ChatsHubViewModel,
    chatThread: ChatThreadViewModel,
    agents: AgentsStudioViewModel,
): Boolean = when (action) {
    is HyloSystemAction.OpenBrowserHandoff -> {
        val machineId = action.machineId.ifBlank { primaryMachineId }
        if (primaryMachineId.isBlank() || machineId.isBlank() || action.sessionId.isBlank()) {
            false
        } else if (action.machineId.isNotBlank() && action.machineId != primaryMachineId) {
            deck.switchPrimaryMachine(action.machineId)
            false
        } else {
            deck.selectDestination(TopLevelDestination.CHATS)
            chatThread.openExistingSession(
                machineId = machineId,
                profileName = action.profileName,
                sessionId = action.sessionId,
                fallbackTitle = action.title,
            )
            chatThread.requestBrowserHandoffAutoOpen(
                sessionId = action.sessionId,
                requestId = action.requestId,
                browserSessionId = action.browserSessionId,
            )
            true
        }
    }

    is HyloSystemAction.OpenTeammate -> {
        val machineId = action.machineId.ifBlank { primaryMachineId }
        if (primaryMachineId.isBlank() || machineId.isBlank() || availableProfiles.isEmpty()) {
            false
        } else if (action.machineId.isNotBlank() && action.machineId != primaryMachineId) {
            deck.switchPrimaryMachine(action.machineId)
            false
        } else {
            val profile = availableProfiles.firstOrNull { it.profileName == action.profileName }
            deck.selectDestination(TopLevelDestination.CHATS)
            val canonicalId = action.canonicalSessionId?.takeIf { it.isNotBlank() }
            when {
                canonicalId != null -> {
                    deck.selectAgentProfile(action.profileName)
                    chatThread.openExistingSession(
                        machineId = machineId,
                        profileName = action.profileName,
                        sessionId = canonicalId,
                        fallbackTitle = profile?.canonicalSessionTitle.orEmpty(),
                        fallbackModel = profile?.modelName.orEmpty(),
                    )
                }

                profile != null -> chatsHub.openTeammateThread(profile) { target ->
                    deck.selectAgentProfile(target.profileName)
                    chatThread.openExistingSession(
                        machineId = target.machineId,
                        profileName = target.profileName,
                        sessionId = target.sessionId,
                        fallbackTitle = target.title,
                        fallbackModel = target.model,
                    )
                }

                else -> Unit // Unknown profile: fall back cleanly to the Chats roster.
            }
            true
        }
    }

    is HyloSystemAction.OpenLivingBoard -> {
        val machineId = action.machineId.ifBlank { primaryMachineId }
        if (primaryMachineId.isBlank() || machineId.isBlank() || availableProfiles.isEmpty()) {
            false
        } else if (action.machineId.isNotBlank() && action.machineId != primaryMachineId) {
            deck.switchPrimaryMachine(action.machineId)
            false
        } else {
            if (action.isTodayBoard) {
                deck.selectDestination(TopLevelDestination.CHATS)
                chatsHub.openTodaySheet()
            } else {
                val profileName = action.profileName
                if (profileName.isNotBlank()) {
                    deck.selectAgentProfile(profileName)
                    agents.requestExpandLivingBoard(profileName)
                }
                deck.selectDestination(TopLevelDestination.AGENTS)
            }
            true
        }
    }

    else -> false
}
