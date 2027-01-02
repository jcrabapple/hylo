package app.pixelmark.hylo.core.genui.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.genui.model.GenUiBlock
import app.pixelmark.hylo.core.genui.model.KpiFigure
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp")
class GenUiKpisResponsiveLayoutTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun kpisBlock_withThreeItemsOnCompactPhone_rendersTwoTopCardsAndFullWidthThirdCard() {
        val kpis = GenUiBlock.Kpis(
            path = "kpis",
            items = listOf(
                KpiFigure(label = "Requests / sec", displayValue = "14.2k"),
                KpiFigure(label = "p99 Latency", displayValue = "38 ms"),
                KpiFigure(label = "Error Rate", displayValue = "0.02%"),
            ),
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                Box(modifier = Modifier.width(358.dp)) {
                    GenUiKpisBlockView(
                        kpis = kpis,
                        availableWidth = 358.dp,
                    )
                }
            }
        }

        val reqBounds = composeTestRule.onNodeWithText("Requests / sec")
            .fetchSemanticsNode().parent!!.boundsInRoot
        val latencyBounds = composeTestRule.onNodeWithText("p99 Latency")
            .fetchSemanticsNode().parent!!.boundsInRoot
        val errorBounds = composeTestRule.onNodeWithText("Error Rate")
            .fetchSemanticsNode().parent!!.boundsInRoot

        // Top pair sits side-by-side with equal widths
        assertTrue(abs(reqBounds.top - latencyBounds.top) <= 1.5f)
        assertTrue(reqBounds.right <= latencyBounds.left + 0.5f)
        assertTrue(abs(reqBounds.width - latencyBounds.width) <= 2f)

        // Third KPI sits below the top pair and spans the full width (no empty half-width hole)
        assertTrue(reqBounds.bottom <= errorBounds.top + 0.5f)
        assertTrue(
            "Expected third KPI left (${errorBounds.left}) to match first KPI left (${reqBounds.left})",
            abs(errorBounds.left - reqBounds.left) <= 1.5f,
        )
        assertTrue(
            "Expected third KPI right (${errorBounds.right}) to match second KPI right (${latencyBounds.right})",
            abs(errorBounds.right - latencyBounds.right) <= 1.5f,
        )
        assertTrue(
            "Expected third KPI width (${errorBounds.width}) to exceed single half-width card (${reqBounds.width})",
            errorBounds.width > reqBounds.width * 1.8f,
        )
    }
}
