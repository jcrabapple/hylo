package app.pixelmark.hylo.core.designsystem.shape

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.core.designsystem.component.HyloGroupedRowContainer
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedCardGroup
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedCardItem
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HyloShapeScaleGuardTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun shapeTokens_matchNormativeNineStepScaleAndNestedRule() {
        assertEquals(4.dp, HyloShapeTokens.ExtraSmallRadius)
        assertEquals(8.dp, HyloShapeTokens.SmallRadius)
        assertEquals(12.dp, HyloShapeTokens.MediumRadius)
        assertEquals(16.dp, HyloShapeTokens.LargeRadius)
        assertEquals(20.dp, HyloShapeTokens.LargeIncreasedRadius)
        assertEquals(28.dp, HyloShapeTokens.ExtraLargeRadius)
        assertEquals(32.dp, HyloShapeTokens.ExtraLargeIncreasedRadius)
        assertEquals(48.dp, HyloShapeTokens.ExtraExtraLargeRadius)
        assertEquals(CircleShape, HyloShapeTokens.Full)

        assertEquals(16.dp, HyloShapeTokens.nestedCornerRadius(outerRadius = 32.dp, padding = 16.dp))
        assertEquals(8.dp, HyloShapeTokens.nestedCornerRadius(outerRadius = 20.dp, padding = 12.dp))
        assertEquals(4.dp, HyloShapeTokens.nestedCornerRadius(outerRadius = 8.dp, padding = 8.dp))
        assertEquals(4.dp, HyloShapeTokens.nestedCornerRadius(outerRadius = 16.dp, padding = 14.dp))

        assertEquals(
            RoundedCornerShape(16.dp),
            HyloShapeTokens.segmentedItemShape(index = 0, count = 1),
        )
        assertEquals(
            RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomEnd = 4.dp, bottomStart = 4.dp),
            HyloShapeTokens.segmentedItemShape(index = 0, count = 2),
        )
        assertEquals(
            RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomEnd = 16.dp, bottomStart = 16.dp),
            HyloShapeTokens.segmentedItemShape(index = 1, count = 2),
        )
    }

    @Test
    fun expressiveContainers_defaultToLargeOuterAndExtraSmallInnerRadii() {
        val repoRoot = findRepoRoot()
        val containersFile = File(
            repoRoot,
            "core/designsystem/src/main/kotlin/app/pixelmark/hylo/core/designsystem/component/HyloExpressiveContainers.kt",
        )
        assertTrue("Expected HyloExpressiveContainers.kt at ${containersFile.path}", containersFile.isFile)
        val source = containersFile.readText()

        val cardGroupSignature = Regex(
            """fun\s+HyloSegmentedCardGroup\s*\(([^)]*)\)""",
            RegexOption.DOT_MATCHES_ALL,
        ).find(source)?.groupValues?.get(1)
        assertTrue(
            "HyloSegmentedCardGroup must default outerRadius to HyloShapeTokens.LargeRadius",
            cardGroupSignature?.contains("outerRadius: Dp = HyloShapeTokens.LargeRadius") == true,
        )

        val groupedRowSignature = Regex(
            """fun\s+HyloGroupedRowContainer\s*\(([^)]*)\)""",
            RegexOption.DOT_MATCHES_ALL,
        ).find(source)?.groupValues?.get(1)
        assertTrue(
            "HyloGroupedRowContainer must default outerRadius to HyloShapeTokens.LargeRadius",
            groupedRowSignature?.contains("outerRadius: Dp = HyloShapeTokens.LargeRadius") == true,
        )
        assertTrue(
            "HyloGroupedRowContainer must default innerRadius to HyloShapeTokens.ExtraSmallRadius",
            groupedRowSignature?.contains("innerRadius: Dp = HyloShapeTokens.ExtraSmallRadius") == true,
        )

        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                HyloSegmentedCardGroup(modifier = Modifier.testTag("default_card_group")) {
                    HyloSegmentedCardItem {
                        Text("Item A", modifier = Modifier.padding(12.dp))
                    }
                    HyloGroupedRowContainer(
                        index = 0,
                        count = 2,
                        modifier = Modifier.testTag("default_grouped_row"),
                    ) {
                        Text("Row 0", modifier = Modifier.padding(12.dp))
                    }
                }
            }
        }

        composeTestRule.onNodeWithTag("default_card_group").assertIsDisplayed()
        composeTestRule.onNodeWithTag("default_grouped_row").assertIsDisplayed()
    }

    @Test
    fun uiSources_containNoOffScaleCornerRadiusLiteralsOutsideHyloShapes() {
        val repoRoot = findRepoRoot()
        val scanRoots = listOf(
            File(repoRoot, "app/src/main"),
            File(repoRoot, "core/designsystem/src/main"),
        )
        val allowedScaleDp = setOf(0.0, 4.0, 8.0, 12.0, 16.0, 20.0, 28.0, 32.0, 48.0)
        val roundedCornerRegex = Regex("""RoundedCornerShape\s*\(([^)]*)\)""", RegexOption.DOT_MATCHES_ALL)
        val dpLiteralRegex = Regex("""(\d+(?:\.\d+)?)\s*\.dp""")
        val radiusParamRegex = Regex("""(outerRadius|innerRadius)\s*(?::\s*Dp\s*)?=\s*(\d+(?:\.\d+)?)\.dp""")

        val violations = mutableListOf<String>()
        for (root in scanRoots) {
            assertTrue("Expected source directory at ${root.path}", root.isDirectory)
            root.walkTopDown()
                .filter { it.isFile && it.extension == "kt" && it.name != "HyloShapes.kt" }
                .forEach { file ->
                    val content = file.readText()
                    val relativePath = file.relativeTo(repoRoot).path

                    roundedCornerRegex.findAll(content).forEach { match ->
                        val badRadii = dpLiteralRegex.findAll(match.groupValues[1])
                            .map { it.groupValues[1].toDouble() }
                            .filter { it !in allowedScaleDp }
                            .toList()
                        if (badRadii.isNotEmpty()) {
                            val line = content.substring(0, match.range.first).count { it == '\n' } + 1
                            violations += "$relativePath:$line off-scale RoundedCornerShape radii=$badRadii"
                        }
                    }

                    radiusParamRegex.findAll(content).forEach { match ->
                        val radiusValue = match.groupValues[2].toDouble()
                        if (radiusValue !in allowedScaleDp) {
                            val line = content.substring(0, match.range.first).count { it == '\n' } + 1
                            violations += "$relativePath:$line off-scale ${match.value}"
                        }
                    }
                }
        }

        assertTrue(
            "Found off-scale corner radius literals outside HyloShapes.kt:\n${violations.joinToString("\n")}",
            violations.isEmpty(),
        )
    }

    private fun findRepoRoot(): File {
        var current: File? = File(System.getProperty("user.dir")).canonicalFile
        while (current != null) {
            if (File(current, "settings.gradle.kts").isFile) {
                return current
            }
            current = current.parentFile
        }
        error("Could not locate repository root containing settings.gradle.kts from ${System.getProperty("user.dir")}")
    }
}
