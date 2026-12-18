package app.pixelmark.hylo.core.designsystem.shape

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Normative 9-step M3 Expressive corner scale for Atelier Switchboard
 * (`D3`, `docs/creative/DIRECTION-wave1-m3e.md`).
 */
object HyloShapeTokens {
    val ExtraSmallRadius: Dp = 4.dp
    val SmallRadius: Dp = 8.dp
    val MediumRadius: Dp = 12.dp
    val LargeRadius: Dp = 16.dp
    val LargeIncreasedRadius: Dp = 20.dp
    val ExtraLargeRadius: Dp = 28.dp
    val ExtraLargeIncreasedRadius: Dp = 32.dp
    val ExtraExtraLargeRadius: Dp = 48.dp

    val ExtraSmall: CornerBasedShape = RoundedCornerShape(ExtraSmallRadius)
    val Small: CornerBasedShape = RoundedCornerShape(SmallRadius)
    val Medium: CornerBasedShape = RoundedCornerShape(MediumRadius)
    val Large: CornerBasedShape = RoundedCornerShape(LargeRadius)
    val LargeIncreased: CornerBasedShape = RoundedCornerShape(LargeIncreasedRadius)
    val ExtraLarge: CornerBasedShape = RoundedCornerShape(ExtraLargeRadius)
    val ExtraLargeIncreased: CornerBasedShape = RoundedCornerShape(ExtraLargeIncreasedRadius)
    val ExtraExtraLarge: CornerBasedShape = RoundedCornerShape(ExtraExtraLargeRadius)
    val Full: CornerBasedShape = CircleShape

    /**
     * Enforces nested-container corner harmony: `innerRadius = max(4.dp, outerRadius - padding)`.
     */
    fun nestedCornerRadius(outerRadius: Dp, padding: Dp): Dp =
        maxOf(ExtraSmallRadius, outerRadius - padding)

    /**
     * Corner compression helper for `SegmentedListItem` stacks (`16.dp` outer corners, `4.dp` inner seams).
     */
    fun segmentedItemShape(
        index: Int,
        count: Int,
        outerRadius: Dp = LargeRadius,
        innerRadius: Dp = ExtraSmallRadius,
    ): CornerBasedShape {
        if (count <= 1) {
            return RoundedCornerShape(outerRadius)
        }
        val top = if (index == 0) outerRadius else innerRadius
        val bottom = if (index == count - 1) outerRadius else innerRadius
        return RoundedCornerShape(
            topStart = top,
            topEnd = top,
            bottomEnd = bottom,
            bottomStart = bottom,
        )
    }
}

val HyloShapes: Shapes = Shapes(
    extraSmall = HyloShapeTokens.ExtraSmall,
    small = HyloShapeTokens.Small,
    medium = HyloShapeTokens.Medium,
    large = HyloShapeTokens.Large,
    largeIncreased = HyloShapeTokens.LargeIncreased,
    extraLarge = HyloShapeTokens.ExtraLarge,
    extraLargeIncreased = HyloShapeTokens.ExtraLargeIncreased,
    extraExtraLarge = HyloShapeTokens.ExtraExtraLarge,
)

/** 9th step (`full` pill / circle) alongside M3E's 8-step [Shapes] tokens. */
val Shapes.full: CornerBasedShape
    get() = HyloShapeTokens.Full
