package app.pixelmark.hylo.core.designsystem.theme

import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import app.pixelmark.hylo.core.designsystem.color.HyloPaletteEngine
import app.pixelmark.hylo.core.designsystem.color.HyloSemanticColors
import app.pixelmark.hylo.core.designsystem.color.LocalHyloSemanticColorsProvider
import app.pixelmark.hylo.core.designsystem.color.LocalHyloSyntaxPalette
import app.pixelmark.hylo.core.designsystem.color.PaletteSource
import app.pixelmark.hylo.core.designsystem.color.rememberHyloSyntaxPalette
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.LocalHyloCalmerMotion
import app.pixelmark.hylo.core.designsystem.shape.HyloShapes
import app.pixelmark.hylo.core.designsystem.spacing.HyloSpacing
import app.pixelmark.hylo.core.designsystem.spacing.LocalHyloSpacingProvider
import app.pixelmark.hylo.core.designsystem.type.HyloTypography

/**
 * Root Hylo Material 3 Expressive theme (`D3`, `D4`, `D5`).
 *
 * Wraps [MaterialExpressiveTheme] with three-tier HCT color generation (`Signature`, `Dynamic`,
 * `AgentSeed`), AMOLED Pure-Black dark override, `Google Sans Flex` 30-style variable typography,
 * 9-step corner tokens, and the `Calmer Motion` accessibility toggle.
 */
@Composable
fun HyloExpressiveTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    paletteSource: PaletteSource = PaletteSource.Signature,
    amoledBlack: Boolean = false,
    calmerMotion: Boolean = false,
    animatePaletteTransition: Boolean = true,
    shapes: Shapes = HyloShapes,
    typography: Typography? = null,
    spacing: HyloSpacing = HyloSpacing.Default,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val systemReducedMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false)
    }
    val effectiveCalmerMotion = calmerMotion || systemReducedMotion
    val motionScheme = HyloMotion.resolveMotionScheme(calmerMotion = effectiveCalmerMotion)
    val targetColorScheme = HyloPaletteEngine.rememberHyloColorScheme(
        paletteSource = paletteSource,
        darkTheme = darkTheme,
        amoledBlack = amoledBlack,
    )
    val syntaxPalette = rememberHyloSyntaxPalette(targetColorScheme)
    val colorScheme = if (animatePaletteTransition) {
        animateHyloColorScheme(
            target = targetColorScheme,
            effectsSpec = motionScheme.defaultEffectsSpec(),
        )
    } else {
        targetColorScheme
    }
    val targetSemanticColors = remember(targetColorScheme, darkTheme, amoledBlack) {
        HyloPaletteEngine.buildSemanticColors(
            colorScheme = targetColorScheme,
            darkTheme = darkTheme,
            amoledBlack = amoledBlack,
        )
    }
    val semanticColors = if (animatePaletteTransition) {
        animateHyloSemanticColors(
            target = targetSemanticColors,
            effectsSpec = motionScheme.defaultEffectsSpec(),
        )
    } else {
        targetSemanticColors
    }
    val resolvedTypography = typography ?: HyloTypography.rememberTypography()

    CompositionLocalProvider(
        LocalHyloCalmerMotion provides effectiveCalmerMotion,
        LocalHyloSyntaxPalette provides syntaxPalette,
    ) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            motionScheme = motionScheme,
            shapes = shapes,
            typography = resolvedTypography,
        ) {
            CompositionLocalProvider(
                LocalContentColor provides colorScheme.onSurface,
                LocalHyloSemanticColorsProvider provides semanticColors,
                LocalHyloSpacingProvider provides spacing,
                content = content,
            )
        }
    }
}

@Composable
internal fun animateHyloColorScheme(
    target: ColorScheme,
    effectsSpec: FiniteAnimationSpec<Color>,
): ColorScheme {
    val primary by animateColorAsState(target.primary, effectsSpec, label = "hylo_primary")
    val onPrimary by animateColorAsState(target.onPrimary, effectsSpec, label = "hylo_onPrimary")
    val primaryContainer by animateColorAsState(target.primaryContainer, effectsSpec, label = "hylo_primaryContainer")
    val onPrimaryContainer by animateColorAsState(target.onPrimaryContainer, effectsSpec, label = "hylo_onPrimaryContainer")
    val inversePrimary by animateColorAsState(target.inversePrimary, effectsSpec, label = "hylo_inversePrimary")
    val secondary by animateColorAsState(target.secondary, effectsSpec, label = "hylo_secondary")
    val onSecondary by animateColorAsState(target.onSecondary, effectsSpec, label = "hylo_onSecondary")
    val secondaryContainer by animateColorAsState(target.secondaryContainer, effectsSpec, label = "hylo_secondaryContainer")
    val onSecondaryContainer by animateColorAsState(target.onSecondaryContainer, effectsSpec, label = "hylo_onSecondaryContainer")
    val tertiary by animateColorAsState(target.tertiary, effectsSpec, label = "hylo_tertiary")
    val onTertiary by animateColorAsState(target.onTertiary, effectsSpec, label = "hylo_onTertiary")
    val tertiaryContainer by animateColorAsState(target.tertiaryContainer, effectsSpec, label = "hylo_tertiaryContainer")
    val onTertiaryContainer by animateColorAsState(target.onTertiaryContainer, effectsSpec, label = "hylo_onTertiaryContainer")
    val background by animateColorAsState(target.background, effectsSpec, label = "hylo_background")
    val onBackground by animateColorAsState(target.onBackground, effectsSpec, label = "hylo_onBackground")
    val surface by animateColorAsState(target.surface, effectsSpec, label = "hylo_surface")
    val onSurface by animateColorAsState(target.onSurface, effectsSpec, label = "hylo_onSurface")
    val surfaceVariant by animateColorAsState(target.surfaceVariant, effectsSpec, label = "hylo_surfaceVariant")
    val onSurfaceVariant by animateColorAsState(target.onSurfaceVariant, effectsSpec, label = "hylo_onSurfaceVariant")
    val surfaceTint by animateColorAsState(target.surfaceTint, effectsSpec, label = "hylo_surfaceTint")
    val inverseSurface by animateColorAsState(target.inverseSurface, effectsSpec, label = "hylo_inverseSurface")
    val inverseOnSurface by animateColorAsState(target.inverseOnSurface, effectsSpec, label = "hylo_inverseOnSurface")
    val surfaceDim by animateColorAsState(target.surfaceDim, effectsSpec, label = "hylo_surfaceDim")
    val surfaceBright by animateColorAsState(target.surfaceBright, effectsSpec, label = "hylo_surfaceBright")
    val surfaceContainerLowest by animateColorAsState(target.surfaceContainerLowest, effectsSpec, label = "hylo_surfaceLowest")
    val surfaceContainerLow by animateColorAsState(target.surfaceContainerLow, effectsSpec, label = "hylo_surfaceLow")
    val surfaceContainer by animateColorAsState(target.surfaceContainer, effectsSpec, label = "hylo_surfaceContainer")
    val surfaceContainerHigh by animateColorAsState(target.surfaceContainerHigh, effectsSpec, label = "hylo_surfaceHigh")
    val surfaceContainerHighest by animateColorAsState(target.surfaceContainerHighest, effectsSpec, label = "hylo_surfaceHighest")
    val outline by animateColorAsState(target.outline, effectsSpec, label = "hylo_outline")
    val outlineVariant by animateColorAsState(target.outlineVariant, effectsSpec, label = "hylo_outlineVariant")
    val scrim by animateColorAsState(target.scrim, effectsSpec, label = "hylo_scrim")
    val error by animateColorAsState(target.error, effectsSpec, label = "hylo_error")
    val onError by animateColorAsState(target.onError, effectsSpec, label = "hylo_onError")
    val errorContainer by animateColorAsState(target.errorContainer, effectsSpec, label = "hylo_errorContainer")
    val onErrorContainer by animateColorAsState(target.onErrorContainer, effectsSpec, label = "hylo_onErrorContainer")
    val primaryFixed by animateColorAsState(target.primaryFixed, effectsSpec, label = "hylo_primaryFixed")
    val primaryFixedDim by animateColorAsState(target.primaryFixedDim, effectsSpec, label = "hylo_primaryFixedDim")
    val onPrimaryFixed by animateColorAsState(target.onPrimaryFixed, effectsSpec, label = "hylo_onPrimaryFixed")
    val onPrimaryFixedVariant by animateColorAsState(target.onPrimaryFixedVariant, effectsSpec, label = "hylo_onPrimaryFixedVariant")
    val secondaryFixed by animateColorAsState(target.secondaryFixed, effectsSpec, label = "hylo_secondaryFixed")
    val secondaryFixedDim by animateColorAsState(target.secondaryFixedDim, effectsSpec, label = "hylo_secondaryFixedDim")
    val onSecondaryFixed by animateColorAsState(target.onSecondaryFixed, effectsSpec, label = "hylo_onSecondaryFixed")
    val onSecondaryFixedVariant by animateColorAsState(target.onSecondaryFixedVariant, effectsSpec, label = "hylo_onSecondaryFixedVariant")
    val tertiaryFixed by animateColorAsState(target.tertiaryFixed, effectsSpec, label = "hylo_tertiaryFixed")
    val tertiaryFixedDim by animateColorAsState(target.tertiaryFixedDim, effectsSpec, label = "hylo_tertiaryFixedDim")
    val onTertiaryFixed by animateColorAsState(target.onTertiaryFixed, effectsSpec, label = "hylo_onTertiaryFixed")
    val onTertiaryFixedVariant by animateColorAsState(target.onTertiaryFixedVariant, effectsSpec, label = "hylo_onTertiaryFixedVariant")

    return target.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        inversePrimary = inversePrimary,
        secondary = secondary,
        onSecondary = onSecondary,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onSecondaryContainer,
        tertiary = tertiary,
        onTertiary = onTertiary,
        tertiaryContainer = tertiaryContainer,
        onTertiaryContainer = onTertiaryContainer,
        background = background,
        onBackground = onBackground,
        surface = surface,
        onSurface = onSurface,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = onSurfaceVariant,
        surfaceTint = surfaceTint,
        inverseSurface = inverseSurface,
        inverseOnSurface = inverseOnSurface,
        surfaceDim = surfaceDim,
        surfaceBright = surfaceBright,
        surfaceContainerLowest = surfaceContainerLowest,
        surfaceContainerLow = surfaceContainerLow,
        surfaceContainer = surfaceContainer,
        surfaceContainerHigh = surfaceContainerHigh,
        surfaceContainerHighest = surfaceContainerHighest,
        outline = outline,
        outlineVariant = outlineVariant,
        scrim = scrim,
        error = error,
        onError = onError,
        errorContainer = errorContainer,
        onErrorContainer = onErrorContainer,
        primaryFixed = primaryFixed,
        primaryFixedDim = primaryFixedDim,
        onPrimaryFixed = onPrimaryFixed,
        onPrimaryFixedVariant = onPrimaryFixedVariant,
        secondaryFixed = secondaryFixed,
        secondaryFixedDim = secondaryFixedDim,
        onSecondaryFixed = onSecondaryFixed,
        onSecondaryFixedVariant = onSecondaryFixedVariant,
        tertiaryFixed = tertiaryFixed,
        tertiaryFixedDim = tertiaryFixedDim,
        onTertiaryFixed = onTertiaryFixed,
        onTertiaryFixedVariant = onTertiaryFixedVariant,
    )
}

@Composable
private fun animateHyloSemanticColors(
    target: HyloSemanticColors,
    effectsSpec: FiniteAnimationSpec<Color>,
): HyloSemanticColors {
    val success by animateColorAsState(target.success, effectsSpec, label = "hylo_semantic_success")
    val onSuccess by animateColorAsState(target.onSuccess, effectsSpec, label = "hylo_semantic_onSuccess")
    val successContainer by animateColorAsState(target.successContainer, effectsSpec, label = "hylo_semantic_successContainer")
    val onSuccessContainer by animateColorAsState(target.onSuccessContainer, effectsSpec, label = "hylo_semantic_onSuccessContainer")
    val warning by animateColorAsState(target.warning, effectsSpec, label = "hylo_semantic_warning")
    val onWarning by animateColorAsState(target.onWarning, effectsSpec, label = "hylo_semantic_onWarning")
    val warningContainer by animateColorAsState(target.warningContainer, effectsSpec, label = "hylo_semantic_warningContainer")
    val onWarningContainer by animateColorAsState(target.onWarningContainer, effectsSpec, label = "hylo_semantic_onWarningContainer")
    val error by animateColorAsState(target.error, effectsSpec, label = "hylo_semantic_error")
    val onError by animateColorAsState(target.onError, effectsSpec, label = "hylo_semantic_onError")
    val errorContainer by animateColorAsState(target.errorContainer, effectsSpec, label = "hylo_semantic_errorContainer")
    val onErrorContainer by animateColorAsState(target.onErrorContainer, effectsSpec, label = "hylo_semantic_onErrorContainer")
    val diffAddedContainer by animateColorAsState(target.diffAddedContainer, effectsSpec, label = "hylo_semantic_diffAddedContainer")
    val onDiffAddedContainer by animateColorAsState(target.onDiffAddedContainer, effectsSpec, label = "hylo_semantic_onDiffAddedContainer")
    val diffRemovedContainer by animateColorAsState(target.diffRemovedContainer, effectsSpec, label = "hylo_semantic_diffRemovedContainer")
    val onDiffRemovedContainer by animateColorAsState(target.onDiffRemovedContainer, effectsSpec, label = "hylo_semantic_onDiffRemovedContainer")
    val link by animateColorAsState(target.link, effectsSpec, label = "hylo_semantic_link")
    val muted by animateColorAsState(target.muted, effectsSpec, label = "hylo_semantic_muted")

    return HyloSemanticColors(
        success = success,
        onSuccess = onSuccess,
        successContainer = successContainer,
        onSuccessContainer = onSuccessContainer,
        warning = warning,
        onWarning = onWarning,
        warningContainer = warningContainer,
        onWarningContainer = onWarningContainer,
        error = error,
        onError = onError,
        errorContainer = errorContainer,
        onErrorContainer = onErrorContainer,
        diffAddedContainer = diffAddedContainer,
        onDiffAddedContainer = onDiffAddedContainer,
        diffRemovedContainer = diffRemovedContainer,
        onDiffRemovedContainer = onDiffRemovedContainer,
        link = link,
        muted = muted,
    )
}
