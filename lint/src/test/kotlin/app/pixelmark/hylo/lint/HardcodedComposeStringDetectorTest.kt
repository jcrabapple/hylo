package app.pixelmark.hylo.lint

import com.android.tools.lint.checks.infrastructure.LintDetectorTest
import com.android.tools.lint.detector.api.Detector
import com.android.tools.lint.detector.api.Issue
import org.junit.Test

@Suppress("UnstableApiUsage")
class HardcodedComposeStringDetectorTest : LintDetectorTest() {

    override fun getDetector(): Detector = HardcodedComposeStringDetector()

    override fun getIssues(): List<Issue> = listOf(
        HardcodedComposeStringDetector.HARDCODED_COMPOSE_TEXT,
        HardcodedComposeStringDetector.HARDCODED_CONTENT_DESCRIPTION,
    )

    private val composeStubs = kotlin(
        """
        package androidx.compose.material3

        fun Text(text: String) {}
        fun Icon(contentDescription: String?) {}
        """,
    ).indented()

    private val runtimeStubs = kotlin(
        """
        package androidx.compose.runtime

        annotation class Composable
        """,
    ).indented()

    private val previewStubs = kotlin(
        """
        package androidx.compose.ui.tooling.preview

        annotation class Preview
        """,
    ).indented()

    private val semanticsStubs = kotlin(
        """
        package androidx.compose.ui.semantics

        interface SemanticsPropertyReceiver {
            var contentDescription: String
            var stateDescription: String
        }

        fun semantics(block: SemanticsPropertyReceiver.() -> Unit) {}
        """,
    ).indented()

    private val resStubs = kotlin(
        """
        package androidx.compose.ui.res

        fun stringResource(id: Int): String = ""
        """,
    ).indented()

    @Test
    fun testFlagsHardcodedTextAndContentDescription() {
        lint()
            .files(
                composeStubs,
                runtimeStubs,
                semanticsStubs,
                kotlin(
                    """
                    package test

                    import androidx.compose.material3.Icon
                    import androidx.compose.material3.Text
                    import androidx.compose.runtime.Composable
                    import androidx.compose.ui.semantics.semantics

                    @Composable
                    fun Sample(count: Int, expanded: Boolean) {
                        Text("Hello world")
                        Text(text = "${'$'}count unread")
                        Text(if (expanded) "Hide" else "Show")
                        Icon(contentDescription = "Close dialog")
                        semantics {
                            contentDescription = "Loading"
                            stateDescription = if (expanded) "Expanded" else "Collapsed"
                        }
                    }
                    """,
                ).indented(),
            )
            .run()
            .expect(
                """
                src/test/test.kt:10: Error: Hardcoded string literal in Compose Text; use stringResource() or pluralStringResource(). [HardcodedComposeText]
                    Text("Hello world")
                         ~~~~~~~~~~~~~
                src/test/test.kt:11: Error: Hardcoded string literal in Compose Text; use stringResource() or pluralStringResource(). [HardcodedComposeText]
                    Text(text = "${'$'}count unread")
                                ~~~~~~~~~~~~~~~
                src/test/test.kt:12: Error: Hardcoded string literal in Compose Text; use stringResource() or pluralStringResource(). [HardcodedComposeText]
                    Text(if (expanded) "Hide" else "Show")
                         ~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~
                src/test/test.kt:13: Error: Hardcoded string literal in contentDescription; use stringResource() or pass null for decorative icons. [HardcodedContentDescription]
                    Icon(contentDescription = "Close dialog")
                                              ~~~~~~~~~~~~~~
                src/test/test.kt:15: Error: Hardcoded string literal assigned to contentDescription; use stringResource(). [HardcodedContentDescription]
                        contentDescription = "Loading"
                                             ~~~~~~~~~
                src/test/test.kt:16: Error: Hardcoded string literal assigned to stateDescription; use stringResource(). [HardcodedContentDescription]
                        stateDescription = if (expanded) "Expanded" else "Collapsed"
                                           ~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~
                6 errors, 0 warnings
                """.trimIndent(),
            )
    }

    @Test
    fun testAllowsResourcesNullsSymbolsAndPreviews() {
        lint()
            .files(
                composeStubs,
                runtimeStubs,
                previewStubs,
                resStubs,
                kotlin(
                    """
                    package test

                    import androidx.compose.material3.Icon
                    import androidx.compose.material3.Text
                    import androidx.compose.runtime.Composable
                    import androidx.compose.ui.res.stringResource
                    import androidx.compose.ui.tooling.preview.Preview

                    @Composable
                    fun CleanSample(dynamicTitle: String, count: Int) {
                        Text(stringResource(1))
                        Text(dynamicTitle)
                        Text("·")
                        Text("${'$'}count")
                        Icon(contentDescription = null)
                        Icon(contentDescription = stringResource(2))
                    }

                    @Preview
                    @Composable
                    fun SamplePreview() {
                        Text("Preview text")
                        Icon(contentDescription = "Preview icon")
                    }
                    """,
                ).indented(),
            )
            .run()
            .expectClean()
    }
}
