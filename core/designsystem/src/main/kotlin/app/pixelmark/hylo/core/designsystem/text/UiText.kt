package app.pixelmark.hylo.core.designsystem.text

import android.content.Context
import android.content.res.Resources
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource

/**
 * Localizable text abstraction that allows ViewModels, coordinators, and background services
 * to emit Android string/plural resource references or dynamic server/user text without
 * holding a [Context] or hardcoding English copy.
 */
@Immutable
sealed interface UiText {

    /**
     * Already-resolved or server-supplied dynamic text that does not map to a local resource.
     */
    @Immutable
    data class DynamicString(val value: String) : UiText

    /**
     * Reference to an Android `<string>` resource with optional positional format arguments.
     */
    @Immutable
    class StringResource(
        @param:StringRes val resId: Int,
        vararg val args: Any,
    ) : UiText {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is StringResource) return false
            return resId == other.resId && args.contentEquals(other.args)
        }

        override fun hashCode(): Int = 31 * resId + args.contentHashCode()

        override fun toString(): String =
            "StringResource(resId=$resId, args=${args.contentToString()})"
    }

    /**
     * Reference to an Android `<plurals>` resource with a [quantity] and optional format arguments.
     */
    @Immutable
    class PluralResource(
        @param:PluralsRes val resId: Int,
        val quantity: Int,
        vararg val args: Any,
    ) : UiText {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is PluralResource) return false
            return resId == other.resId &&
                quantity == other.quantity &&
                args.contentEquals(other.args)
        }

        override fun hashCode(): Int {
            var result = resId
            result = 31 * result + quantity
            result = 31 * result + args.contentHashCode()
            return result
        }

        override fun toString(): String =
            "PluralResource(resId=$resId, quantity=$quantity, args=${args.contentToString()})"
    }

    @Composable
    fun asString(): String = when (this) {
        is DynamicString -> value
        is StringResource -> if (args.isEmpty()) {
            stringResource(resId)
        } else {
            stringResource(resId, *args)
        }
        is PluralResource -> if (args.isEmpty()) {
            pluralStringResource(resId, quantity)
        } else {
            pluralStringResource(resId, quantity, *args)
        }
    }

    fun asString(context: Context): String = asString(context.resources)

    fun asString(resources: Resources): String = when (this) {
        is DynamicString -> value
        is StringResource -> if (args.isEmpty()) {
            resources.getString(resId)
        } else {
            resources.getString(resId, *args)
        }
        is PluralResource -> if (args.isEmpty()) {
            resources.getQuantityString(resId, quantity)
        } else {
            resources.getQuantityString(resId, quantity, *args)
        }
    }
}
