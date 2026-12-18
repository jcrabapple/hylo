package app.pixelmark.hylo.core.designsystem.motion

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * CompositionLocal propagating Hylo's `Calmer Motion` accessibility preference down the tree (`D5`, `W2-D10`).
 */
val LocalHyloCalmerMotion: ProvidableCompositionLocal<Boolean> = staticCompositionLocalOf { false }

/**
 * M3 Expressive motion physics helpers (`D5`, `docs/creative/DIRECTION-wave1-m3e.md`).
 *
 * Enforces strict separation between:
 * - Spatial springs (`spatialFast`, `spatialDefault`, `spatialSlow`) for geometry, position,
 *   corner radii, and polygon morphs.
 * - Effects springs (`effectsFast`, `effectsDefault`, `effectsSlow`, `damping = 1.0`) for
 *   colors, container tints, and alpha crossfades with zero overshoot.
 */
object HyloMotion {
    val MinimumTouchTarget: Dp = 48.dp

    fun resolveMotionScheme(calmerMotion: Boolean): MotionScheme =
        if (calmerMotion) {
            MotionScheme.standard()
        } else {
            MotionScheme.expressive()
        }

    @Composable
    fun <T> spatialFast(): FiniteAnimationSpec<T> = MaterialTheme.motionScheme.fastSpatialSpec()

    @Composable
    fun <T> spatialDefault(): FiniteAnimationSpec<T> = MaterialTheme.motionScheme.defaultSpatialSpec()

    @Composable
    fun <T> spatialSlow(): FiniteAnimationSpec<T> = MaterialTheme.motionScheme.slowSpatialSpec()

    @Composable
    fun <T> effectsFast(): FiniteAnimationSpec<T> = MaterialTheme.motionScheme.fastEffectsSpec()

    @Composable
    fun <T> effectsDefault(): FiniteAnimationSpec<T> = MaterialTheme.motionScheme.defaultEffectsSpec()

    @Composable
    fun <T> effectsSlow(): FiniteAnimationSpec<T> = MaterialTheme.motionScheme.slowEffectsSpec()
}
