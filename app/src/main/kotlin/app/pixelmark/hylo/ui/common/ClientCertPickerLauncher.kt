package app.pixelmark.hylo.ui.common

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Handler
import android.os.Looper
import android.security.KeyChain
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Abstraction over Android [KeyChain.choosePrivateKeyAlias] so Robolectric UI tests can
 * deterministically select or cancel a client certificate alias without system IPC dialogs.
 */
fun interface ClientCertPickerLauncher {
    fun launch(
        context: Context,
        host: String?,
        port: Int,
        preselectedAlias: String?,
        onAliasSelected: (String?) -> Unit,
    )

    companion object {
        val AndroidKeyChain: ClientCertPickerLauncher = ClientCertPickerLauncher { context, host, port, preselectedAlias, onAliasSelected ->
            val activity = context.findActivity() ?: return@ClientCertPickerLauncher
            val mainHandler = Handler(Looper.getMainLooper())
            KeyChain.choosePrivateKeyAlias(
                activity,
                { alias ->
                    mainHandler.post { onAliasSelected(alias) }
                },
                null,
                null,
                host,
                port,
                preselectedAlias,
            )
        }

        fun parseHostAndPort(rawUrl: String?): Pair<String?, Int> {
            val trimmed = rawUrl?.trim().orEmpty()
            if (trimmed.isEmpty()) return null to -1
            val parsed = trimmed.toHttpUrlOrNull() ?: return null to -1
            return parsed.host to parsed.port
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
