package app.pixelmark.hylo.core.designsystem.type

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TypographyScaleAuditTest {

    @Test
    fun mainSourcesOutsideHyloTypography_containZeroLiteralSpFontSizeOverrides() {
        val repoRoot = locateRepoRoot()
        val scannedFiles = mutableListOf<File>()
        val violations = mutableListOf<String>()

        repoRoot.walkTopDown()
            .onEnter { dir -> dir.name !in EXCLUDED_DIRS }
            .filter { file ->
                file.isFile &&
                    file.extension == "kt" &&
                    file.invariantSeparatorsPath.contains("/src/main/") &&
                    !file.invariantSeparatorsPath.endsWith(ALLOWED_TYPOGRAPHY_FILE_SUFFIX)
            }
            .sortedBy { it.invariantSeparatorsPath }
            .forEach { file ->
                scannedFiles += file
                val relativePath = file.relativeTo(repoRoot).invariantSeparatorsPath
                file.readLines().forEachIndexed { index, line ->
                    if (LITERAL_FONT_SIZE_SP_REGEX.containsMatchIn(line)) {
                        violations += "$relativePath:${index + 1}: ${line.trim()}"
                    }
                }
            }

        assertTrue(
            "Expected to scan main Kotlin source files under ${repoRoot.absolutePath}, found 0",
            scannedFiles.isNotEmpty(),
        )
        assertTrue(
            "Found ${violations.size} literal `fontSize = N.sp` override(s) outside HyloTypography.kt. " +
                "Map text directly to MaterialTheme.typography tokens instead:\n" +
                violations.joinToString("\n"),
            violations.isEmpty(),
        )
    }

    @Test
    fun literalFontSizeRegex_matchesIntegerAndFractionalSpOverridesOnly() {
        assertTrue(LITERAL_FONT_SIZE_SP_REGEX.containsMatchIn("fontSize = 10.sp,"))
        assertTrue(LITERAL_FONT_SIZE_SP_REGEX.containsMatchIn("style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp)"))
        assertTrue(LITERAL_FONT_SIZE_SP_REGEX.containsMatchIn("fontSize=15.5.sp"))
        assertFalse(LITERAL_FONT_SIZE_SP_REGEX.containsMatchIn("fontSize = activeFontSize,"))
        assertFalse(LITERAL_FONT_SIZE_SP_REGEX.containsMatchIn("lineHeight = 17.5.sp,"))
        assertFalse(LITERAL_FONT_SIZE_SP_REGEX.containsMatchIn("letterSpacing = 0.5.sp,"))
    }

    private fun locateRepoRoot(): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (dir != null) {
            if (File(dir, "settings.gradle.kts").isFile) {
                return dir
            }
            dir = dir.parentFile
        }
        error("Could not locate repository root containing settings.gradle.kts from user.dir=${System.getProperty("user.dir")}")
    }

    private companion object {
        val EXCLUDED_DIRS = setOf(".git", ".gradle", "build", ".idea")
        const val ALLOWED_TYPOGRAPHY_FILE_SUFFIX =
            "core/designsystem/src/main/kotlin/app/pixelmark/hylo/core/designsystem/type/HyloTypography.kt"
        val LITERAL_FONT_SIZE_SP_REGEX = Regex("""\bfontSize\s*=\s*\d+(?:\.\d+)?\.sp\b""")
    }
}
