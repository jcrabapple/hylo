package app.pixelmark.hylo.system.intent

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import app.pixelmark.hylo.MainActivity
import app.pixelmark.hylo.core.database.prefs.ChatDraftsRepository
import app.pixelmark.hylo.system.notifications.HyloNotificationActionReceiver
import app.pixelmark.hylo.system.notifications.InboxNotificationPoster
import app.pixelmark.hylo.ui.chat.HyloBubbleChatActivity
import app.pixelmark.hylo.ui.navigation.TopLevelDestination
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale

enum class StartNewChatSource {
    INTERNAL,
    SHARE_SHEET,
    PROCESS_TEXT,
}

sealed interface HyloSystemAction {
    data class OpenSession(
        val machineId: String,
        val profileName: String,
        val sessionId: String,
        val title: String = "",
        val model: String = "",
    ) : HyloSystemAction

    data class StartNewChat(
        val initialText: String? = null,
        val sharedImageUris: List<Uri> = emptyList(),
        val sharedFileUris: List<Uri> = emptyList(),
        val cachedImagePaths: List<String> = emptyList(),
        val cachedFilePaths: List<String> = emptyList(),
        val cachedFileDisplayNames: Map<String, String> = emptyMap(),
        val cachedFileMimeTypes: Map<String, String> = emptyMap(),
        val droppedImageCount: Int = 0,
        val droppedFileCount: Int = 0,
        val profileOverride: String? = null,
        val targetMachineId: String? = null,
        val targetProfileName: String? = null,
        val targetSessionId: String? = null,
        val targetSessionTitle: String = "",
        val targetSessionModel: String = "",
        val requiresConfirmation: Boolean = false,
        val appendToActiveChat: Boolean = false,
        val source: StartNewChatSource = StartNewChatSource.INTERNAL,
        val textWasTruncated: Boolean = false,
    ) : HyloSystemAction

    data class PairGateway(
        val rawUrl: String,
    ) : HyloSystemAction

    data class SelectDestination(
        val destination: TopLevelDestination,
        val configCategory: String? = null,
    ) : HyloSystemAction

    data class OpenBrowserHandoff(
        val machineId: String,
        val profileName: String,
        val sessionId: String,
        val requestId: String,
        val browserSessionId: String,
        val title: String = "",
    ) : HyloSystemAction

    data class OpenTeammate(
        val machineId: String,
        val profileName: String,
        val canonicalSessionId: String? = null,
    ) : HyloSystemAction

    data class OpenLivingBoard(
        val machineId: String,
        val profileName: String,
        val blockId: String,
        val isTodayBoard: Boolean = false,
    ) : HyloSystemAction

    data class OpenHermesInbox(
        val machineId: String = "",
        val remoteItemId: Long? = null,
        val lane: String? = null,
    ) : HyloSystemAction

    data class PairHermesInbox(
        val rawPairUri: String,
    ) : HyloSystemAction
}

data class HyloBubbleChatArgs(
    val machineId: String,
    val profileName: String,
    val sessionId: String,
    val title: String = "",
    val model: String = "",
)

object HyloSystemIntents {
    const val ACTION_NEW_CHAT: String = "app.pixelmark.hylo.action.NEW_CHAT"
    const val ACTION_OPEN_SESSION: String = "app.pixelmark.hylo.action.OPEN_SESSION"
    const val ACTION_OPEN_BUBBLE_CHAT: String = "app.pixelmark.hylo.action.OPEN_BUBBLE_CHAT"
    const val ACTION_OPEN_DESTINATION: String = "app.pixelmark.hylo.action.OPEN_DESTINATION"
    const val ACTION_OPEN_BROWSER_HANDOFF: String = "app.pixelmark.hylo.action.OPEN_BROWSER_HANDOFF"
    const val ACTION_OPEN_TEAMMATE: String = "app.pixelmark.hylo.action.OPEN_TEAMMATE"
    const val ACTION_OPEN_BOARD: String = "app.pixelmark.hylo.action.OPEN_BOARD"
    const val ACTION_STOP_KEEP_ALIVE: String = "app.pixelmark.hylo.action.STOP_KEEP_ALIVE"
    const val ACTION_NOTIFICATION_APPROVAL: String = "app.pixelmark.hylo.action.NOTIFICATION_APPROVAL"
    const val ACTION_NOTIFICATION_CLARIFY_REPLY: String = "app.pixelmark.hylo.action.NOTIFICATION_CLARIFY_REPLY"
    const val ACTION_NOTIFICATION_QUICK_REPLY: String = "app.pixelmark.hylo.action.NOTIFICATION_QUICK_REPLY"

    const val MAX_SHARED_TEXT_CHARS: Int = 16_000
    const val MAX_SHARED_TEXT_UTF8_BYTES: Int = ChatDraftsRepository.MAX_DRAFT_BYTES
    const val MAX_SHARED_IMAGES: Int = 4
    const val MAX_SHARED_FILES: Int = 4
    const val MAX_CONNECT_URL_CHARS: Int = 2_048

    const val EXTRA_MACHINE_ID: String = "app.pixelmark.hylo.extra.MACHINE_ID"
    const val EXTRA_PROFILE_NAME: String = "app.pixelmark.hylo.extra.PROFILE_NAME"
    const val EXTRA_SESSION_ID: String = "app.pixelmark.hylo.extra.SESSION_ID"
    const val EXTRA_SESSION_TITLE: String = "app.pixelmark.hylo.extra.SESSION_TITLE"
    const val EXTRA_SESSION_MODEL: String = "app.pixelmark.hylo.extra.SESSION_MODEL"
    const val EXTRA_DESTINATION: String = "app.pixelmark.hylo.extra.DESTINATION"
    const val EXTRA_INITIAL_TEXT: String = "app.pixelmark.hylo.extra.INITIAL_TEXT"
    const val EXTRA_INTERNAL_TOKEN: String = "app.pixelmark.hylo.extra.INTERNAL_TOKEN"
    const val EXTRA_REQUEST_ID: String = "app.pixelmark.hylo.extra.REQUEST_ID"
    const val EXTRA_QUESTION_ID: String = "app.pixelmark.hylo.extra.QUESTION_ID"
    const val EXTRA_APPROVED_ONCE: String = "app.pixelmark.hylo.extra.APPROVED_ONCE"
    const val EXTRA_NOTIFICATION_ID: String = "app.pixelmark.hylo.extra.NOTIFICATION_ID"
    const val EXTRA_BROWSER_SESSION_ID: String = "app.pixelmark.hylo.extra.BROWSER_SESSION_ID"
    const val EXTRA_CANONICAL_SESSION_ID: String = "app.pixelmark.hylo.extra.CANONICAL_SESSION_ID"
    const val EXTRA_BLOCK_ID: String = "app.pixelmark.hylo.extra.BLOCK_ID"
    const val EXTRA_IS_TODAY_BOARD: String = "app.pixelmark.hylo.extra.IS_TODAY_BOARD"
    const val EXTRA_CONFIG_CATEGORY: String = "app.pixelmark.hylo.extra.CONFIG_CATEGORY"
    const val ANDROID16_SYSTEM_CATEGORY_KEY: String = "__app_android16_system__"
    const val KEY_REMOTE_INPUT_REPLY: String = "hylo_remote_input_reply"

    private const val INTERNAL_PREFS_NAME: String = "hylo_internal_intent_auth"
    private const val PREF_INTERNAL_TOKEN: String = "internal_token"
    private const val TOKEN_BYTES: Int = 32

    @Volatile
    private var cachedInternalToken: String? = null

    internal fun warmInternalTokenAsync(
        context: Context,
        scope: CoroutineScope,
    ) {
        if (cachedInternalToken != null) return
        val appContext = context.applicationContext
        scope.launch(Dispatchers.IO) {
            runCatching { getOrCreateInternalToken(appContext) }
        }
    }

    internal fun getOrCreateInternalToken(context: Context): String {
        cachedInternalToken?.let { return it }
        synchronized(this) {
            cachedInternalToken?.let { return it }
            val prefs = context.applicationContext.getSharedPreferences(INTERNAL_PREFS_NAME, Context.MODE_PRIVATE)
            val existing = prefs.getString(PREF_INTERNAL_TOKEN, null)?.takeIf { it.isNotBlank() }
            if (existing != null) {
                cachedInternalToken = existing
                return existing
            }

            val bytes = ByteArray(TOKEN_BYTES)
            SecureRandom().nextBytes(bytes)
            val generated = bytes.joinToString("") { "%02x".format(it) }
            prefs.edit { putString(PREF_INTERNAL_TOKEN, generated) }
            cachedInternalToken = generated
            return generated
        }
    }

    internal fun hasValidInternalToken(context: Context, intent: Intent): Boolean {
        val provided = intent.getStringExtra(EXTRA_INTERNAL_TOKEN) ?: return false
        val expected = getOrCreateInternalToken(context)
        return MessageDigest.isEqual(
            provided.toByteArray(Charsets.UTF_8),
            expected.toByteArray(Charsets.UTF_8),
        )
    }

    fun newChatIntent(
        context: Context,
        profileOverride: String? = null,
        initialText: String? = null,
    ): Intent = Intent(context, MainActivity::class.java).apply {
        action = ACTION_NEW_CHAT
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        putExtra(EXTRA_INTERNAL_TOKEN, getOrCreateInternalToken(context))
        if (!profileOverride.isNullOrBlank()) putExtra(EXTRA_PROFILE_NAME, profileOverride)
        if (!initialText.isNullOrBlank()) putExtra(EXTRA_INITIAL_TEXT, initialText)
    }

    fun openSessionIntent(
        context: Context,
        machineId: String,
        profileName: String,
        sessionId: String,
        title: String = "",
        model: String = "",
    ): Intent = Intent(context, MainActivity::class.java).apply {
        action = ACTION_OPEN_SESSION
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        putExtra(EXTRA_INTERNAL_TOKEN, getOrCreateInternalToken(context))
        putExtra(EXTRA_MACHINE_ID, machineId)
        putExtra(EXTRA_PROFILE_NAME, profileName)
        putExtra(EXTRA_SESSION_ID, sessionId)
        if (title.isNotBlank()) putExtra(EXTRA_SESSION_TITLE, title)
        if (model.isNotBlank()) putExtra(EXTRA_SESSION_MODEL, model)
    }

    fun bubbleChatIntent(
        context: Context,
        machineId: String,
        profileName: String,
        sessionId: String,
        title: String = "",
        model: String = "",
    ): Intent = Intent(context, HyloBubbleChatActivity::class.java).apply {
        action = ACTION_OPEN_BUBBLE_CHAT
        putExtra(EXTRA_INTERNAL_TOKEN, getOrCreateInternalToken(context))
        putExtra(EXTRA_MACHINE_ID, machineId)
        putExtra(EXTRA_PROFILE_NAME, profileName.ifBlank { "default" })
        putExtra(EXTRA_SESSION_ID, sessionId)
        if (title.isNotBlank()) putExtra(EXTRA_SESSION_TITLE, title)
        if (model.isNotBlank()) putExtra(EXTRA_SESSION_MODEL, model)
    }

    /**
     * Explicit, internally signed, API 31+ `FLAG_MUTABLE` [PendingIntent] required by Android
     * `BubbleMetadata.Builder`. Constructs the explicit [Intent] inline so Android Lint
     * `MutableImplicitPendingIntent` verifies component binding directly.
     */
    fun bubbleChatPendingIntent(
        context: Context,
        requestCode: Int,
        machineId: String,
        profileName: String,
        sessionId: String,
        title: String = "",
        model: String = "",
    ): PendingIntent {
        val intent = Intent(context, HyloBubbleChatActivity::class.java).apply {
            action = ACTION_OPEN_BUBBLE_CHAT
            putExtra(EXTRA_INTERNAL_TOKEN, getOrCreateInternalToken(context))
            putExtra(EXTRA_MACHINE_ID, machineId)
            putExtra(EXTRA_PROFILE_NAME, profileName.ifBlank { "default" })
            putExtra(EXTRA_SESSION_ID, sessionId)
            if (title.isNotBlank()) putExtra(EXTRA_SESSION_TITLE, title)
            if (model.isNotBlank()) putExtra(EXTRA_SESSION_MODEL, model)
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        return PendingIntent.getActivity(context, requestCode, intent, flags)
    }

    fun parseBubbleChatIntent(context: Context, intent: Intent?): HyloBubbleChatArgs? {
        if (intent == null || intent.action != ACTION_OPEN_BUBBLE_CHAT) return null
        if (!hasValidInternalToken(context, intent)) return null
        val machineId = intent.getStringExtra(EXTRA_MACHINE_ID)?.trim().orEmpty()
        val sessionId = intent.getStringExtra(EXTRA_SESSION_ID)?.trim().orEmpty()
        if (machineId.isBlank() || sessionId.isBlank()) return null
        return HyloBubbleChatArgs(
            machineId = machineId,
            profileName = intent.getStringExtra(EXTRA_PROFILE_NAME)?.trim().orEmpty().ifBlank { "default" },
            sessionId = sessionId,
            title = intent.getStringExtra(EXTRA_SESSION_TITLE).orEmpty(),
            model = intent.getStringExtra(EXTRA_SESSION_MODEL).orEmpty(),
        )
    }

    fun openDestinationIntent(
        context: Context,
        destination: TopLevelDestination,
        configCategory: String? = null,
    ): Intent = Intent(context, MainActivity::class.java).apply {
        action = ACTION_OPEN_DESTINATION
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        putExtra(EXTRA_INTERNAL_TOKEN, getOrCreateInternalToken(context))
        putExtra(EXTRA_DESTINATION, destination.name)
        if (!configCategory.isNullOrBlank()) putExtra(EXTRA_CONFIG_CATEGORY, configCategory)
    }

    /** Signed tap-to-open intent for the in-app `Android 16 System` settings sub-screen. */
    fun openAndroid16SystemIntent(context: Context): Intent =
        openDestinationIntent(
            context = context,
            destination = TopLevelDestination.HOST,
            configCategory = ANDROID16_SYSTEM_CATEGORY_KEY,
        )

    /** Signed stop action for the opt-in `"Keep teammate alerts live"` foreground service notification. */
    fun notificationKeepAliveStopIntent(context: Context): Intent =
        Intent(context, app.pixelmark.hylo.system.sync.HyloKeepAliveActionReceiver::class.java).apply {
            action = ACTION_STOP_KEEP_ALIVE
            putExtra(EXTRA_INTERNAL_TOKEN, getOrCreateInternalToken(context))
        }

    fun openBrowserHandoffIntent(
        context: Context,
        machineId: String,
        profileName: String,
        sessionId: String,
        requestId: String,
        browserSessionId: String,
        title: String = "",
    ): Intent = Intent(context, MainActivity::class.java).apply {
        action = ACTION_OPEN_BROWSER_HANDOFF
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        putExtra(EXTRA_INTERNAL_TOKEN, getOrCreateInternalToken(context))
        putExtra(EXTRA_MACHINE_ID, machineId)
        putExtra(EXTRA_PROFILE_NAME, profileName)
        putExtra(EXTRA_SESSION_ID, sessionId)
        putExtra(EXTRA_REQUEST_ID, requestId)
        putExtra(EXTRA_BROWSER_SESSION_ID, browserSessionId)
        if (title.isNotBlank()) putExtra(EXTRA_SESSION_TITLE, title)
    }

    fun openTeammateIntent(
        context: Context,
        machineId: String,
        profileName: String,
        canonicalSessionId: String? = null,
    ): Intent = Intent(context, MainActivity::class.java).apply {
        action = ACTION_OPEN_TEAMMATE
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        putExtra(EXTRA_INTERNAL_TOKEN, getOrCreateInternalToken(context))
        putExtra(EXTRA_MACHINE_ID, machineId)
        putExtra(EXTRA_PROFILE_NAME, profileName)
        if (!canonicalSessionId.isNullOrBlank()) {
            putExtra(EXTRA_CANONICAL_SESSION_ID, canonicalSessionId.trim())
        }
    }

    fun openBoardIntent(
        context: Context,
        machineId: String,
        profileName: String,
        blockId: String,
        isTodayBoard: Boolean = false,
    ): Intent = Intent(context, MainActivity::class.java).apply {
        action = ACTION_OPEN_BOARD
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        putExtra(EXTRA_INTERNAL_TOKEN, getOrCreateInternalToken(context))
        putExtra(EXTRA_MACHINE_ID, machineId)
        putExtra(EXTRA_PROFILE_NAME, profileName)
        putExtra(EXTRA_BLOCK_ID, blockId)
        putExtra(EXTRA_IS_TODAY_BOARD, isTodayBoard)
    }

    fun activityPendingIntent(
        context: Context,
        requestCode: Int,
        intent: Intent,
    ): PendingIntent = PendingIntent.getActivity(
        context,
        requestCode,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun notificationApprovalIntent(
        context: Context,
        requestId: String,
        notificationId: Int,
        approveOnce: Boolean,
        machineId: String = "",
        profileName: String = "",
        sessionId: String = "",
    ): Intent = Intent(context, HyloNotificationActionReceiver::class.java).apply {
        action = ACTION_NOTIFICATION_APPROVAL
        putExtra(EXTRA_INTERNAL_TOKEN, getOrCreateInternalToken(context))
        putExtra(EXTRA_REQUEST_ID, requestId)
        putExtra(EXTRA_NOTIFICATION_ID, notificationId)
        putExtra(EXTRA_APPROVED_ONCE, approveOnce)
        if (machineId.isNotBlank()) putExtra(EXTRA_MACHINE_ID, machineId)
        if (profileName.isNotBlank()) putExtra(EXTRA_PROFILE_NAME, profileName)
        if (sessionId.isNotBlank()) putExtra(EXTRA_SESSION_ID, sessionId)
    }

    fun notificationClarifyReplyIntent(
        context: Context,
        requestId: String,
        questionId: String,
        notificationId: Int,
        machineId: String = "",
        profileName: String = "",
        sessionId: String = "",
    ): Intent = Intent(context, HyloNotificationActionReceiver::class.java).apply {
        action = ACTION_NOTIFICATION_CLARIFY_REPLY
        putExtra(EXTRA_INTERNAL_TOKEN, getOrCreateInternalToken(context))
        putExtra(EXTRA_REQUEST_ID, requestId)
        putExtra(EXTRA_QUESTION_ID, questionId)
        putExtra(EXTRA_NOTIFICATION_ID, notificationId)
        if (machineId.isNotBlank()) putExtra(EXTRA_MACHINE_ID, machineId)
        if (profileName.isNotBlank()) putExtra(EXTRA_PROFILE_NAME, profileName)
        if (sessionId.isNotBlank()) putExtra(EXTRA_SESSION_ID, sessionId)
    }

    fun notificationQuickReplyIntent(
        context: Context,
        machineId: String,
        profileName: String,
        sessionId: String,
        notificationId: Int,
    ): Intent = Intent(context, HyloNotificationActionReceiver::class.java).apply {
        action = ACTION_NOTIFICATION_QUICK_REPLY
        putExtra(EXTRA_INTERNAL_TOKEN, getOrCreateInternalToken(context))
        putExtra(EXTRA_MACHINE_ID, machineId)
        putExtra(EXTRA_PROFILE_NAME, profileName)
        putExtra(EXTRA_SESSION_ID, sessionId)
        putExtra(EXTRA_NOTIFICATION_ID, notificationId)
    }

    fun broadcastPendingIntent(
        context: Context,
        requestCode: Int,
        intent: Intent,
        mutable: Boolean = false,
    ): PendingIntent {
        val flags = if (mutable) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        }
        return PendingIntent.getBroadcast(context, requestCode, intent, flags)
    }

    fun parseSystemAction(context: Context, intent: Intent?): HyloSystemAction? {
        if (intent == null) return null
        return when (intent.action) {
            ACTION_NEW_CHAT -> {
                if (!hasValidInternalToken(context, intent)) return null
                val (clampedText, wasTruncated) = clampSharedTextUtf8(intent.getStringExtra(EXTRA_INITIAL_TEXT))
                HyloSystemAction.StartNewChat(
                    initialText = clampedText,
                    profileOverride = intent.getStringExtra(EXTRA_PROFILE_NAME)?.trim()?.takeIf { it.isNotBlank() },
                    requiresConfirmation = false,
                    source = StartNewChatSource.INTERNAL,
                    textWasTruncated = wasTruncated,
                )
            }

            ACTION_OPEN_SESSION -> {
                if (!hasValidInternalToken(context, intent)) return null
                val sessionId = intent.getStringExtra(EXTRA_SESSION_ID)?.trim().orEmpty()
                if (sessionId.isBlank()) {
                    null
                } else {
                    HyloSystemAction.OpenSession(
                        machineId = intent.getStringExtra(EXTRA_MACHINE_ID)?.trim().orEmpty(),
                        profileName = intent.getStringExtra(EXTRA_PROFILE_NAME)?.trim().orEmpty().ifBlank { "default" },
                        sessionId = sessionId,
                        title = intent.getStringExtra(EXTRA_SESSION_TITLE).orEmpty(),
                        model = intent.getStringExtra(EXTRA_SESSION_MODEL).orEmpty(),
                    )
                }
            }

            ACTION_OPEN_DESTINATION -> {
                if (!hasValidInternalToken(context, intent)) return null
                val rawDest = intent.getStringExtra(EXTRA_DESTINATION).orEmpty()
                val destination = TopLevelDestination.entries.firstOrNull { it.name == rawDest }
                    ?: return null
                HyloSystemAction.SelectDestination(
                    destination = destination,
                    configCategory = intent.getStringExtra(EXTRA_CONFIG_CATEGORY)
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() },
                )
            }

            ACTION_OPEN_BROWSER_HANDOFF -> {
                if (!hasValidInternalToken(context, intent)) return null
                val sessionId = intent.getStringExtra(EXTRA_SESSION_ID)?.trim().orEmpty()
                val requestId = intent.getStringExtra(EXTRA_REQUEST_ID)?.trim().orEmpty()
                if (sessionId.isBlank() || requestId.isBlank()) {
                    null
                } else {
                    HyloSystemAction.OpenBrowserHandoff(
                        machineId = intent.getStringExtra(EXTRA_MACHINE_ID)?.trim().orEmpty(),
                        profileName = intent.getStringExtra(EXTRA_PROFILE_NAME)?.trim().orEmpty().ifBlank { "default" },
                        sessionId = sessionId,
                        requestId = requestId,
                        browserSessionId = intent.getStringExtra(EXTRA_BROWSER_SESSION_ID)?.trim().orEmpty(),
                        title = intent.getStringExtra(EXTRA_SESSION_TITLE).orEmpty(),
                    )
                }
            }

            ACTION_OPEN_TEAMMATE -> {
                if (!hasValidInternalToken(context, intent)) return null
                val profileName = intent.getStringExtra(EXTRA_PROFILE_NAME)?.trim().orEmpty()
                if (profileName.isBlank()) {
                    null
                } else {
                    HyloSystemAction.OpenTeammate(
                        machineId = intent.getStringExtra(EXTRA_MACHINE_ID)?.trim().orEmpty(),
                        profileName = profileName,
                        canonicalSessionId = intent.getStringExtra(EXTRA_CANONICAL_SESSION_ID)
                            ?.trim()
                            ?.takeIf { it.isNotEmpty() },
                    )
                }
            }

            ACTION_OPEN_BOARD -> {
                if (!hasValidInternalToken(context, intent)) return null
                val blockId = intent.getStringExtra(EXTRA_BLOCK_ID)?.trim().orEmpty()
                if (blockId.isBlank()) {
                    null
                } else {
                    HyloSystemAction.OpenLivingBoard(
                        machineId = intent.getStringExtra(EXTRA_MACHINE_ID)?.trim().orEmpty(),
                        profileName = intent.getStringExtra(EXTRA_PROFILE_NAME)?.trim().orEmpty().ifBlank { "default" },
                        blockId = blockId,
                        isTodayBoard = intent.getBooleanExtra(EXTRA_IS_TODAY_BOARD, false),
                    )
                }
            }

            InboxNotificationPoster.ACTION_OPEN_INBOX -> {
                if (!hasValidInternalToken(context, intent)) return null
                val remoteId = intent.getLongExtra(InboxNotificationPoster.EXTRA_OPEN_INBOX_ITEM_ID, -1L)
                    .takeIf { it > 0L }
                HyloSystemAction.OpenHermesInbox(
                    machineId = intent.getStringExtra(InboxNotificationPoster.EXTRA_OPEN_INBOX_MACHINE_ID)?.trim().orEmpty(),
                    remoteItemId = remoteId,
                    lane = intent.getStringExtra(InboxNotificationPoster.EXTRA_OPEN_INBOX_LANE)?.trim()?.takeIf { it.isNotEmpty() },
                )
            }

            Intent.ACTION_VIEW -> {
                val uri = intent.data
                when {
                    uri != null &&
                        uri.scheme.equals("hermesinbox", ignoreCase = true) &&
                        uri.host.equals("pair", ignoreCase = true) -> {
                        HyloSystemAction.PairHermesInbox(rawPairUri = uri.toString())
                    }
                    uri != null &&
                        uri.scheme.equals("hylo", ignoreCase = true) &&
                        uri.host.equals("connect", ignoreCase = true) -> {
                        val connectUrl = uri.getQueryParameter("url")
                            ?.trim()
                            ?.takeIf { it.isNotEmpty() && it.length <= MAX_CONNECT_URL_CHARS }
                        connectUrl?.let { HyloSystemAction.PairGateway(rawUrl = it) }
                    }
                    else -> null
                }
            }

            Intent.ACTION_SEND -> parseShareSendIntent(context, intent)
            Intent.ACTION_SEND_MULTIPLE -> parseShareMultipleIntent(context, intent)
            Intent.ACTION_PROCESS_TEXT -> parseProcessTextIntent(intent)
            else -> null
        }
    }

    fun clearConsumedSystemAction(intent: Intent?) {
        if (intent == null) return
        if (intent.action == Intent.ACTION_VIEW &&
            intent.data?.scheme.equals("hylo", ignoreCase = true) &&
            intent.data?.host.equals("connect", ignoreCase = true)
        ) {
            intent.action = null
            intent.data = null
            return
        }
        when (intent.action) {
            ACTION_NEW_CHAT,
            ACTION_OPEN_SESSION,
            ACTION_OPEN_DESTINATION,
            ACTION_OPEN_BROWSER_HANDOFF,
            ACTION_OPEN_TEAMMATE,
            ACTION_OPEN_BOARD,
            InboxNotificationPoster.ACTION_OPEN_INBOX,
            Intent.ACTION_SEND,
            Intent.ACTION_SEND_MULTIPLE,
            Intent.ACTION_PROCESS_TEXT,
            -> {
                intent.action = null
                intent.removeExtra(EXTRA_INTERNAL_TOKEN)
                intent.removeExtra(EXTRA_MACHINE_ID)
                intent.removeExtra(EXTRA_PROFILE_NAME)
                intent.removeExtra(EXTRA_SESSION_ID)
                intent.removeExtra(EXTRA_SESSION_TITLE)
                intent.removeExtra(EXTRA_SESSION_MODEL)
                intent.removeExtra(EXTRA_DESTINATION)
                intent.removeExtra(EXTRA_CONFIG_CATEGORY)
                intent.removeExtra(EXTRA_INITIAL_TEXT)
                intent.removeExtra(EXTRA_REQUEST_ID)
                intent.removeExtra(EXTRA_BROWSER_SESSION_ID)
                intent.removeExtra(EXTRA_CANONICAL_SESSION_ID)
                intent.removeExtra(EXTRA_BLOCK_ID)
                intent.removeExtra(EXTRA_IS_TODAY_BOARD)
                intent.removeExtra(InboxNotificationPoster.EXTRA_OPEN_INBOX_MACHINE_ID)
                intent.removeExtra(InboxNotificationPoster.EXTRA_OPEN_INBOX_ITEM_ID)
                intent.removeExtra(InboxNotificationPoster.EXTRA_OPEN_INBOX_LANE)
                intent.removeExtra(InboxNotificationPoster.EXTRA_OPEN_INBOX_BATCH_ID)
                intent.removeExtra(Intent.EXTRA_TEXT)
                intent.removeExtra(Intent.EXTRA_SUBJECT)
                intent.removeExtra(Intent.EXTRA_STREAM)
                intent.removeExtra(Intent.EXTRA_PROCESS_TEXT)
                intent.removeExtra(Intent.EXTRA_PROCESS_TEXT_READONLY)
            }
        }
    }

    private fun parseProcessTextIntent(intent: Intent): HyloSystemAction? {
        // Always treat selected text as read-only even if EXTRA_PROCESS_TEXT_READONLY is false.
        val rawText = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
        val (clampedText, wasTruncated) = clampSharedTextUtf8(rawText)
        if (clampedText == null) return null
        return HyloSystemAction.StartNewChat(
            initialText = clampedText,
            requiresConfirmation = true,
            source = StartNewChatSource.PROCESS_TEXT,
            textWasTruncated = wasTruncated,
        )
    }

    @Suppress("DEPRECATION")
    private fun parseShareSendIntent(context: Context, intent: Intent): HyloSystemAction? {
        val (combinedText, wasTruncated) = combineSubjectAndBodyWithTruncation(
            subject = intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT)?.toString(),
            body = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString(),
        )
        val streamUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }
        val imageUris = mutableListOf<Uri>()
        val fileUris = mutableListOf<Uri>()
        if (streamUri != null && isSafeExternalContentUri(context, streamUri)) {
            if (isImageStreamUri(context, streamUri, intent.type)) {
                imageUris += streamUri
            } else {
                fileUris += streamUri
            }
        }
        if (combinedText.isNullOrBlank() && imageUris.isEmpty() && fileUris.isEmpty()) return null
        return HyloSystemAction.StartNewChat(
            initialText = combinedText,
            sharedImageUris = imageUris,
            sharedFileUris = fileUris,
            requiresConfirmation = true,
            source = StartNewChatSource.SHARE_SHEET,
            textWasTruncated = wasTruncated,
        )
    }

    @Suppress("DEPRECATION")
    private fun parseShareMultipleIntent(context: Context, intent: Intent): HyloSystemAction? {
        val safeUris: List<Uri> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
        } else {
            intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
        }.filter { isSafeExternalContentUri(context, it) }

        val (allImages, allFiles) = safeUris.partition { isImageStreamUri(context, it, intent.type) }
        val cappedImages = allImages.take(MAX_SHARED_IMAGES)
        val droppedImageCount = (allImages.size - cappedImages.size).coerceAtLeast(0)
        val cappedFiles = allFiles.take(MAX_SHARED_FILES)
        val droppedFileCount = (allFiles.size - cappedFiles.size).coerceAtLeast(0)

        val (combinedText, wasTruncated) = combineSubjectAndBodyWithTruncation(
            subject = intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT)?.toString(),
            body = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString(),
        )
        if (cappedImages.isEmpty() && cappedFiles.isEmpty() && combinedText.isNullOrBlank()) return null
        return HyloSystemAction.StartNewChat(
            initialText = combinedText,
            sharedImageUris = cappedImages,
            sharedFileUris = cappedFiles,
            droppedImageCount = droppedImageCount,
            droppedFileCount = droppedFileCount,
            requiresConfirmation = true,
            source = StartNewChatSource.SHARE_SHEET,
            textWasTruncated = wasTruncated,
        )
    }

    private fun isImageStreamUri(
        context: Context,
        uri: Uri,
        intentType: String?,
    ): Boolean {
        val resolvedMime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        return if (resolvedMime != null) {
            resolvedMime.startsWith("image/", ignoreCase = true)
        } else {
            intentType?.startsWith("image/", ignoreCase = true) == true
        }
    }

    private fun combineSubjectAndBodyWithTruncation(
        subject: String?,
        body: String?,
    ): Pair<String?, Boolean> {
        val cleanSubject = subject?.trim().orEmpty()
        val cleanBody = body?.trim().orEmpty()
        val combined = when {
            cleanSubject.isNotBlank() && cleanBody.isNotBlank() && !cleanBody.contains(cleanSubject) ->
                "$cleanSubject\n$cleanBody"
            cleanBody.isNotBlank() -> cleanBody
            cleanSubject.isNotBlank() -> cleanSubject
            else -> null
        }
        return clampSharedTextUtf8(combined)
    }

    internal fun clampSharedTextUtf8(
        raw: String?,
        maxChars: Int = MAX_SHARED_TEXT_CHARS,
        maxUtf8Bytes: Int = MAX_SHARED_TEXT_UTF8_BYTES,
    ): Pair<String?, Boolean> {
        val trimmed = raw?.trim()?.takeIf { it.isNotBlank() } ?: return null to false
        val charCapped = if (trimmed.length > maxChars) {
            val end = if (maxChars > 0 && Character.isHighSurrogate(trimmed[maxChars - 1])) {
                maxChars - 1
            } else {
                maxChars
            }
            trimmed.substring(0, end)
        } else {
            trimmed
        }
        val clamped = ChatDraftsRepository.truncateUtf8Bytes(charCapped, maxUtf8Bytes)
        if (clamped.isBlank()) return null to false
        return clamped to (clamped.length < trimmed.length)
    }
}

internal fun isSafeExternalContentUri(context: Context, uri: Uri): Boolean {
    if (!uri.scheme.equals("content", ignoreCase = true)) return false
    val rawAuthority = uri.authority?.trim().orEmpty()
    if (rawAuthority.isEmpty()) return false
    val authority = rawAuthority.substringAfterLast('@')
    if (authority.isEmpty()) return false
    val pkg = context.packageName
    if (authority.equals(pkg, ignoreCase = true) ||
        authority.startsWith("$pkg.", ignoreCase = true) ||
        authority.startsWith("$pkg:", ignoreCase = true)
    ) {
        return false
    }
    return true
}

internal fun isSafeExternalImageUri(context: Context, uri: Uri): Boolean =
    isSafeExternalContentUri(context, uri)
