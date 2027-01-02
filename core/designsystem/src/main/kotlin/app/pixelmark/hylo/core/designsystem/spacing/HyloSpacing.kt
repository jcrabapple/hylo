package app.pixelmark.hylo.core.designsystem.spacing

import androidx.compose.runtime.CompositionLocal
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Standard 4.dp-based spacing scale for Hylo screen and container layouts (`core/designsystem`).
 *
 * Provided via [LocalHyloSpacing] inside
 * [app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme] and also accessible as
 * compile-time constants via [HyloSpacing.Companion].
 */
@Immutable
data class HyloSpacing(
    val extraSmall: Dp = ExtraSmall,
    val small: Dp = Small,
    val medium: Dp = Medium,
    val large: Dp = Large,
    val extraLarge: Dp = ExtraLarge,
    val extraExtraLarge: Dp = ExtraExtraLarge,
    val screenHorizontal: Dp = ScreenHorizontal,
    val containerPadding: Dp = ContainerPadding,
    val sectionGap: Dp = SectionGap,
    val itemGap: Dp = ItemGap,
) {
    companion object {
        val ExtraSmall: Dp = 4.dp
        val Small: Dp = 8.dp
        val Medium: Dp = 12.dp
        val Large: Dp = 16.dp
        val ExtraLarge: Dp = 24.dp
        val ExtraExtraLarge: Dp = 32.dp

        val ScreenHorizontal: Dp = Large
        val ContainerPadding: Dp = Large
        val SectionGap: Dp = ExtraLarge
        val ItemGap: Dp = Small

        val Default: HyloSpacing = HyloSpacing()
    }
}

internal val LocalHyloSpacingProvider: ProvidableCompositionLocal<HyloSpacing> =
    staticCompositionLocalOf { HyloSpacing.Default }

/**
 * Read-only [CompositionLocal] exposing the active [HyloSpacing] scale for feature modules.
 */
val LocalHyloSpacing: CompositionLocal<HyloSpacing>
    get() = LocalHyloSpacingProvider
