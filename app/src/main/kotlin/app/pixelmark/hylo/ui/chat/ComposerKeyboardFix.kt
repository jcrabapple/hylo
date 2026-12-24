package app.pixelmark.hylo.ui.chat

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextRange

enum class ComposerKeyShortcut {
    SEND,
    TOGGLE_READING_MODE,
    TOGGLE_SIDEBAR,
}

/**
 * Classifies hardware keyboard shortcuts for the chat composer and studio shell:
 * - `Ctrl+Enter` / `Cmd+Enter` -> [ComposerKeyShortcut.SEND]
 * - `Ctrl+.` / `Cmd+.` -> [ComposerKeyShortcut.TOGGLE_READING_MODE]
 * - `Ctrl+B` / `Cmd+B` -> [ComposerKeyShortcut.TOGGLE_SIDEBAR]
 *
 * Plain `Enter`, `Shift+Enter`, `KeyUp`, and chords with `Shift` or `Alt` return `null`.
 */
fun classifyComposerKeyShortcut(
    key: Key,
    type: KeyEventType,
    isCtrlPressed: Boolean,
    isMetaPressed: Boolean,
    isShiftPressed: Boolean,
    isAltPressed: Boolean,
): ComposerKeyShortcut? {
    if (type != KeyEventType.KeyDown) return null
    val hasPrimaryModifier = isCtrlPressed || isMetaPressed
    if (!hasPrimaryModifier || isShiftPressed || isAltPressed) return null
    return when (key) {
        Key.Enter, Key.NumPadEnter -> ComposerKeyShortcut.SEND
        Key.Period -> ComposerKeyShortcut.TOGGLE_READING_MODE
        Key.B -> ComposerKeyShortcut.TOGGLE_SIDEBAR
        else -> null
    }
}

/**
 * Handles hardware keyboard shortcuts inside the chat composer while leaving plain `Enter`
 * untouched for newline insertion and IME composition fixes.
 */
fun Modifier.hyloComposerHardwareShortcuts(
    onSend: () -> Unit,
    onToggleReadingMode: () -> Unit,
): Modifier = onPreviewKeyEvent { event ->
    when (
        classifyComposerKeyShortcut(
            key = event.key,
            type = event.type,
            isCtrlPressed = event.isCtrlPressed,
            isMetaPressed = event.isMetaPressed,
            isShiftPressed = event.isShiftPressed,
            isAltPressed = event.isAltPressed,
        )
    ) {
        ComposerKeyShortcut.SEND -> {
            onSend()
            true
        }
        ComposerKeyShortcut.TOGGLE_READING_MODE -> {
            onToggleReadingMode()
            true
        }
        ComposerKeyShortcut.TOGGLE_SIDEBAR, null -> false
    }
}

/**
 * Inserts a newline reliably on Android soft keyboards (such as Samsung Keyboard and SwiftKey)
 * when using Compose's [TextFieldState]:
 *
 * - While a non-blank word is actively being composed, Compose's default soft-keyboard Enter
 *   can end composition without restarting the IME, causing Samsung Keyboard to duplicate the
 *   last word. Committing via [TextFieldState.edit] restarts the input connection cleanly.
 * - When the composing range is null or blank (e.g. SwiftKey's trailing auto-space after a
 *   finished word), we leave Enter untouched so the keyboard inserts the line break itself
 *   instead of overwriting it.
 */
internal fun Modifier.commitComposingOnEnter(state: TextFieldState): Modifier =
    onPreviewKeyEvent { event ->
        val isPlainEnter = event.type == KeyEventType.KeyDown &&
            (event.key == Key.Enter || event.key == Key.NumPadEnter) &&
            !event.isShiftPressed &&
            !event.isCtrlPressed &&
            !event.isMetaPressed &&
            !event.isAltPressed
        if (!isPlainEnter) return@onPreviewKeyEvent false

        val composing = state.composition ?: return@onPreviewKeyEvent false
        val startIdx = composing.min.coerceIn(0, state.text.length)
        val endIdx = composing.max.coerceIn(startIdx, state.text.length)
        if (state.text.substring(startIdx, endIdx).isBlank()) return@onPreviewKeyEvent false

        state.edit {
            val selStart = selection.min
            replace(selStart, selection.max, "\n")
            selection = TextRange(selStart + 1)
        }
        true
    }
