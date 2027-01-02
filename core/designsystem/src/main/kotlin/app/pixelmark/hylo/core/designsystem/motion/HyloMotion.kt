package app.pixelmark.hylo.core.designsystem.motion

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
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

    /**
     * Paired lead/trail spatial spring specs for asymmetric sliding pill indicators
     * (e.g. `HyloFloatingBottomBar`), resolved from [MaterialTheme.motionScheme].
     */
    @Immutable
    data class SpatialPillSpecs(
        val lead: FiniteAnimationSpec<Float>,
        val trail: FiniteAnimationSpec<Float>,
    )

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

    /**
     * Resolves asymmetric lead/trail spatial specs for sliding navigation pills from
     * [MaterialTheme.motionScheme]. Capture in composition scope before passing into `LaunchedEffect`.
     */
    @Composable
    fun spatialPillSpecs(): SpatialPillSpecs = SpatialPillSpecs(
        lead = spatialFast(),
        trail = spatialSlow(),
    )

    /**
     * Expressive vertical disclosure enter transition combining `spatialDefault()` geometry
     * expansion with `effectsFast()` alpha fade. Falls back to fade-only when `Calmer Motion` is active.
     */
    @Composable
    fun disclosureEnter(): EnterTransition =
        if (LocalHyloCalmerMotion.current) {
            fadeIn(animationSpec = effectsFast())
        } else {
            expandVertically(animationSpec = spatialDefault()) +
                fadeIn(animationSpec = effectsFast())
        }

    /**
     * Expressive vertical disclosure exit transition combining `spatialDefault()` geometry
     * collapse with `effectsFast()` alpha fade. Falls back to fade-only when `Calmer Motion` is active.
     */
    @Composable
    fun disclosureExit(): ExitTransition =
        if (LocalHyloCalmerMotion.current) {
            fadeOut(animationSpec = effectsFast())
        } else {
            shrinkVertically(animationSpec = spatialDefault()) +
                fadeOut(animationSpec = effectsFast())
        }

    /**
     * Critically damped vertical accordion enter transition for list/timeline rows so disclosures
     * glide smoothly without bouncing surrounding items. Falls back to fade-only when `Calmer Motion` is active.
     */
    @Composable
    fun accordionEnter(): EnterTransition =
        if (LocalHyloCalmerMotion.current) {
            fadeIn(animationSpec = effectsFast())
        } else {
            expandVertically(animationSpec = effectsDefault()) +
                fadeIn(animationSpec = effectsFast())
        }

    /**
     * Critically damped vertical accordion exit transition for list/timeline rows so disclosures
     * collapse smoothly without bouncing surrounding items. Falls back to fade-only when `Calmer Motion` is active.
     */
    @Composable
    fun accordionExit(): ExitTransition =
        if (LocalHyloCalmerMotion.current) {
            fadeOut(animationSpec = effectsFast())
        } else {
            shrinkVertically(animationSpec = effectsDefault()) +
                fadeOut(animationSpec = effectsFast())
        }
}
