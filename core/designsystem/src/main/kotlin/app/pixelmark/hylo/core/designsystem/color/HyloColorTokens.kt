package app.pixelmark.hylo.core.designsystem.color

import androidx.compose.ui.graphics.Color

/**
 * Normative Wave 1 Atelier Switchboard color tokens (`D3`, `docs/creative/DIRECTION-wave1-m3e.md`).
 */
object HyloColorTokens {
    const val DEFAULT_PROFILE_NAME: String = "default"

    /** Fixed Hylo house seed (`#4B5CC4`, Cobalt Indigo, `H = 232°`). */
    val HyloSignatureSeed: Color = Color(0xFF4B5CC4)

    /** Pinned error seed (`#BA1A1A`) so warm Copper/Ochre agent hues never collide with errors. */
    val PinnedErrorSeed: Color = Color(0xFFBA1A1A)

    // 8 Curated Vibrant Agent Seeds (Atelier Switchboard)
    val IrisRelay: Color = Color(0xFF6246EA)
    val CopperSpark: Color = Color(0xFFD15B24)
    val OchreSignal: Color = Color(0xFFB86B00)
    val MossStudio: Color = Color(0xFF4B7A1F)
    val JadeCanopy: Color = Color(0xFF1F7A5A)
    val PetrolTeal: Color = Color(0xFF007A87)
    val PlumEditorial: Color = Color(0xFF9E2A6B)
    val SlateDaemon: Color = Color(0xFF4F5D75)

    val CuratedAgentSeeds: List<Color> = listOf(
        IrisRelay,
        CopperSpark,
        OchreSignal,
        MossStudio,
        JadeCanopy,
        PetrolTeal,
        PlumEditorial,
        SlateDaemon,
    )

    // AMOLED Pure-Black surface ramp
    val AmoledBackground: Color = Color(0xFF000000)
    val AmoledSurface: Color = Color(0xFF000000)
    val AmoledSurfaceContainerLowest: Color = Color(0xFF000000)
    val AmoledSurfaceContainerLow: Color = Color(0xFF0A0A0C)
    val AmoledSurfaceContainer: Color = Color(0xFF121216)
    val AmoledSurfaceContainerHigh: Color = Color(0xFF1A1A20)
    val AmoledSurfaceContainerHighest: Color = Color(0xFF22222A)
    val AmoledOutlineVariant: Color = Color(0xFF2A2A34)

    /**
     * Deterministic HCT seed lookup for an agent profile name.
     * Maps `"default"` to [IrisRelay] (`#6246EA`) so the default agent is visually distinct from
     * Onboarding's [HyloSignatureSeed] (`#4B5CC4`).
     */
    fun defaultSeedForProfile(profileName: String): Color {
        if (profileName == DEFAULT_PROFILE_NAME) {
            return IrisRelay
        }
        val index = (profileName.hashCode() and Int.MAX_VALUE) % CuratedAgentSeeds.size
        return CuratedAgentSeeds[index]
    }
}
