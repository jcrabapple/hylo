package app.pixelmark.hylo.core.designsystem.motion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Automated source audit guard enforcing Hylo's Material 3 Expressive motion contract
 * (`docs/creative/DIRECTION-wave1-m3e.md`):
 * - No bare `AnimatedVisibility(...)` calls omitting `enter` or `exit` transitions.
 * - No `animateColorAsState(...)` calls omitting `animationSpec`.
 * - No unapproved raw `spring(...)` / `spring<T>(...)` calls outside `HyloMotion.kt`.
 *
 * Duration-based specs required by Compose APIs (e.g. `infiniteRepeatable(tween(...))` gated on
 * `!calmerMotion`) are permitted. Explicit, documented exceptions may be annotated on the same
 * line or immediately preceding line with `// hylo-motion-allow: <reason>`.
 */
class HyloMotionAuditTest {

    data class MotionAuditViolation(
        val filePath: String,
        val line: Int,
        val rule: String,
        val detail: String,
    ) {
        override fun toString(): String = "$filePath:$line [$rule] $detail"
    }

    @Test
    fun repositorySources_haveNoMotionAuditViolations() {
        val repoRoot = findRepositoryRoot()
        val kotlinFiles = collectProductionKotlinFiles(repoRoot)
        assertTrue(
            "Expected to discover production Kotlin files under app/ and core/",
            kotlinFiles.isNotEmpty(),
        )

        val violations = kotlinFiles.flatMap { file ->
            val relativePath = file.relativeTo(repoRoot).invariantSeparatorsPath
            auditSource(filePath = relativePath, source = file.readText())
        }

        assertTrue(
            "Motion audit found ${violations.size} violation(s):\n${violations.joinToString("\n")}",
            violations.isEmpty(),
        )
    }

    @Test
    fun audit_flagsBareAnimatedVisibility() {
        val sample = """
            @Composable
            fun BadPanel(visible: Boolean, partial: Boolean) {
                AnimatedVisibility(visible = visible) {
                    Text("Bare")
                }
                AnimatedVisibility(
                    visible = partial,
                    enter = HyloMotion.disclosureEnter(),
                ) {
                    Text("Missing exit")
                }
            }
        """.trimIndent()

        val violations = auditSource("app/src/main/kotlin/Sample.kt", sample)
        assertEquals(2, violations.size)
        assertTrue(violations.all { it.rule == RULE_BARE_ANIMATED_VISIBILITY })
    }

    @Test
    fun audit_flagsAnimateColorAsStateWithoutAnimationSpec() {
        val sample = """
            @Composable
            fun BadHighlight(active: Boolean) {
                val border by animateColorAsState(
                    targetValue = if (active) Color.Red else Color.Gray,
                    label = "bad_border",
                )
            }
        """.trimIndent()

        val violations = auditSource("app/src/main/kotlin/Sample.kt", sample)
        assertEquals(1, violations.size)
        assertEquals(RULE_MISSING_COLOR_SPEC, violations.single().rule)
    }

    @Test
    fun audit_flagsRawSpringCallOutsideHyloMotion() {
        val sample = """
            @Composable
            fun BadBar() {
                val lead = spring<Float>(dampingRatio = 1f, stiffness = 400f)
                val trail = spring(dampingRatio = 0.65f, stiffness = 200f)
            }
        """.trimIndent()

        val violations = auditSource("core/designsystem/src/main/kotlin/BadBar.kt", sample)
        assertEquals(2, violations.size)
        assertTrue(violations.all { it.rule == RULE_RAW_SPRING })

        val exemptViolations = auditSource(
            "core/designsystem/src/main/kotlin/app/pixelmark/hylo/core/designsystem/motion/HyloMotion.kt",
            sample,
        )
        assertTrue("HyloMotion.kt is exempt from raw spring rule", exemptViolations.isEmpty())
    }

    @Test
    fun audit_allowsHyloMotionHelpersPositionalSpecAndInfiniteRepeatableTween() {
        val sample = """
            @Composable
            fun CompliantSurface(visible: Boolean, active: Boolean, calmerMotion: Boolean) {
                val color by animateColorAsState(
                    targetValue = if (active) Color.Blue else Color.Gray,
                    animationSpec = HyloMotion.effectsFast(),
                    label = "ok_named",
                )
                val positional by animateColorAsState(Color.Blue, HyloMotion.effectsDefault(), label = "ok_pos")
                val shimmerAlpha = if (calmerMotion) {
                    0.5f
                } else {
                    rememberInfiniteTransition(label = "shimmer").animateFloat(
                        initialValue = 0.35f,
                        targetValue = 0.72f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(durationMillis = 900),
                            repeatMode = RepeatMode.Reverse,
                        ),
                        label = "shimmer_alpha",
                    ).value
                }
                AnimatedVisibility(
                    visible = visible,
                    enter = HyloMotion.disclosureEnter(),
                    exit = HyloMotion.disclosureExit(),
                ) {
                    Text("Compliant")
                }
                // Comments mentioning AnimatedVisibility(visible = x) or spring(stiffness = 100f) are ignored.
                val doc = "animateColorAsState(targetValue = Color.Red)"
            }
        """.trimIndent()

        val violations = auditSource("app/src/main/kotlin/Compliant.kt", sample)
        assertTrue("Expected zero violations, got: $violations", violations.isEmpty())
    }

    @Test
    fun audit_respectsExplicitHyloMotionAllowComment() {
        val sample = """
            @Composable
            fun DocumentedException() {
                // hylo-motion-allow: custom physics required for gesture throw
                val spec = spring<Float>(dampingRatio = 0.8f, stiffness = 500f)
            }
        """.trimIndent()

        val violations = auditSource("app/src/main/kotlin/Exception.kt", sample)
        assertTrue("Expected zero violations with allow comment, got: $violations", violations.isEmpty())
    }

    companion object {
        private const val RULE_BARE_ANIMATED_VISIBILITY = "bare-animated-visibility"
        private const val RULE_MISSING_COLOR_SPEC = "missing-color-animation-spec"
        private const val RULE_RAW_SPRING = "raw-spring-spec"
        private const val ALLOW_DIRECTIVE = "hylo-motion-allow:"

        private val ANIMATED_VISIBILITY_REGEX = Regex("""\bAnimatedVisibility\s*\(""")
        private val ANIMATE_COLOR_REGEX = Regex("""\banimateColorAsState\s*\(""")
        private val RAW_SPRING_REGEX = Regex("""\bspring\s*(?:<[^>]+>\s*)?\(""")

        private fun findRepositoryRoot(): File {
            var dir: File? = File(System.getProperty("user.dir") ?: ".").canonicalFile
            while (dir != null) {
                if (File(dir, "settings.gradle.kts").isFile &&
                    File(dir, "app").isDirectory &&
                    File(dir, "core").isDirectory
                ) {
                    return dir
                }
                dir = dir.parentFile
            }
            error("Could not locate Hylo repository root from ${System.getProperty("user.dir")}")
        }

        private fun collectProductionKotlinFiles(repoRoot: File): List<File> {
            val roots = buildList {
                val appSrc = File(repoRoot, "app/src")
                if (appSrc.isDirectory) add(appSrc)
                File(repoRoot, "core").listFiles()?.filter { it.isDirectory }?.forEach { moduleDir ->
                    val srcDir = File(moduleDir, "src")
                    if (srcDir.isDirectory) add(srcDir)
                }
            }
            return roots.flatMap { srcRoot ->
                srcRoot.listFiles()
                    ?.filter { it.isDirectory && it.name != "test" && it.name != "androidTest" }
                    .orEmpty()
                    .flatMap { variantDir ->
                        variantDir.walkTopDown()
                            .filter { it.isFile && it.extension == "kt" }
                            .toList()
                    }
            }.sortedBy { it.invariantSeparatorsPath }
        }

        internal fun auditSource(filePath: String, source: String): List<MotionAuditViolation> {
            val masked = maskCommentsAndStrings(source)
            val rawLines = source.lines()
            val violations = mutableListOf<MotionAuditViolation>()

            for (match in ANIMATED_VISIBILITY_REGEX.findAll(masked)) {
                val line = lineNumberAt(masked, match.range.first)
                if (isExplicitlyAllowed(rawLines, line)) continue
                val openParen = match.range.last
                val argsText = extractBalancedParenContent(masked, openParen) ?: continue
                val args = splitTopLevelArguments(argsText)
                val namedNames = args.mapNotNull { extractNamedArgumentName(it) }.toSet()
                val positionalCount = args.count { extractNamedArgumentName(it) == null && it.isNotBlank() }
                val hasEnter = "enter" in namedNames || positionalCount >= 3
                val hasExit = "exit" in namedNames || positionalCount >= 4
                if (!hasEnter || !hasExit) {
                    violations += MotionAuditViolation(
                        filePath = filePath,
                        line = line,
                        rule = RULE_BARE_ANIMATED_VISIBILITY,
                        detail = "AnimatedVisibility must specify explicit enter and exit HyloMotion transitions.",
                    )
                }
            }

            for (match in ANIMATE_COLOR_REGEX.findAll(masked)) {
                val line = lineNumberAt(masked, match.range.first)
                if (isExplicitlyAllowed(rawLines, line)) continue
                val openParen = match.range.last
                val argsText = extractBalancedParenContent(masked, openParen) ?: continue
                val args = splitTopLevelArguments(argsText)
                val namedNames = args.mapNotNull { extractNamedArgumentName(it) }.toSet()
                val positionalCount = args.count { extractNamedArgumentName(it) == null && it.isNotBlank() }
                val hasSpec = "animationSpec" in namedNames || positionalCount >= 2
                if (!hasSpec) {
                    violations += MotionAuditViolation(
                        filePath = filePath,
                        line = line,
                        rule = RULE_MISSING_COLOR_SPEC,
                        detail = "animateColorAsState must specify an explicit animationSpec (e.g. HyloMotion.effectsFast()).",
                    )
                }
            }

            val isHyloMotionFile = filePath.endsWith("/HyloMotion.kt") || filePath == "HyloMotion.kt"
            if (!isHyloMotionFile) {
                for (match in RAW_SPRING_REGEX.findAll(masked)) {
                    val line = lineNumberAt(masked, match.range.first)
                    if (isExplicitlyAllowed(rawLines, line)) continue
                    violations += MotionAuditViolation(
                        filePath = filePath,
                        line = line,
                        rule = RULE_RAW_SPRING,
                        detail = "Use HyloMotion spatial/effects tokens backed by MaterialTheme.motionScheme instead of raw spring().",
                    )
                }
            }

            return violations
        }

        private fun isExplicitlyAllowed(rawLines: List<String>, oneBasedLine: Int): Boolean {
            val current = rawLines.getOrNull(oneBasedLine - 1).orEmpty()
            val previous = rawLines.getOrNull(oneBasedLine - 2).orEmpty()
            return current.contains(ALLOW_DIRECTIVE) || previous.contains(ALLOW_DIRECTIVE)
        }

        private fun lineNumberAt(text: String, offset: Int): Int {
            var line = 1
            for (i in 0 until offset.coerceAtMost(text.length)) {
                if (text[i] == '\n') line++
            }
            return line
        }

        private fun extractBalancedParenContent(text: String, openParenIndex: Int): String? {
            var depth = 0
            for (i in openParenIndex until text.length) {
                when (text[i]) {
                    '(' -> depth++
                    ')' -> {
                        depth--
                        if (depth == 0) {
                            return text.substring(openParenIndex + 1, i)
                        }
                    }
                }
            }
            return null
        }

        private fun splitTopLevelArguments(argsText: String): List<String> {
            val result = mutableListOf<String>()
            val current = StringBuilder()
            var parenDepth = 0
            var braceDepth = 0
            var bracketDepth = 0
            var i = 0
            while (i < argsText.length) {
                val ch = argsText[i]
                when (ch) {
                    '(' -> parenDepth++
                    ')' -> parenDepth--
                    '{' -> braceDepth++
                    '}' -> braceDepth--
                    '[' -> bracketDepth++
                    ']' -> bracketDepth--
                    ',' -> if (parenDepth == 0 && braceDepth == 0 && bracketDepth == 0) {
                        result += current.toString().trim()
                        current.clear()
                        i++
                        continue
                    }
                }
                current.append(ch)
                i++
            }
            val tail = current.toString().trim()
            if (tail.isNotEmpty()) {
                result += tail
            }
            return result
        }

        private fun extractNamedArgumentName(arg: String): String? {
            var i = 0
            while (i < arg.length && arg[i].isWhitespace()) i++
            val start = i
            if (start >= arg.length || !(arg[start].isLetter() || arg[start] == '_')) return null
            while (i < arg.length && (arg[i].isLetterOrDigit() || arg[i] == '_')) i++
            val name = arg.substring(start, i)
            while (i < arg.length && arg[i].isWhitespace()) i++
            return if (i < arg.length && arg[i] == '=' && arg.getOrNull(i + 1) != '=') {
                name
            } else {
                null
            }
        }

        /**
         * Masks comments and string/character literals with spaces while preserving newlines
         * so regex matches ignore comments/strings and line numbers remain exact.
         */
        private fun maskCommentsAndStrings(source: String): String {
            val out = StringBuilder(source.length)
            var i = 0
            val n = source.length
            while (i < n) {
                val ch = source[i]
                val next = if (i + 1 < n) source[i + 1] else '\u0000'
                when {
                    ch == '/' && next == '/' -> {
                        while (i < n && source[i] != '\n') {
                            out.append(' ')
                            i++
                        }
                    }
                    ch == '/' && next == '*' -> {
                        var depth = 1
                        out.append("  ")
                        i += 2
                        while (i < n && depth > 0) {
                            val c = source[i]
                            val nx = if (i + 1 < n) source[i + 1] else '\u0000'
                            if (c == '/' && nx == '*') {
                                depth++
                                out.append("  ")
                                i += 2
                            } else if (c == '*' && nx == '/') {
                                depth--
                                out.append("  ")
                                i += 2
                            } else {
                                out.append(if (c == '\n') '\n' else ' ')
                                i++
                            }
                        }
                    }
                    ch == '"' && i + 2 < n && source[i + 1] == '"' && source[i + 2] == '"' -> {
                        out.append("   ")
                        i += 3
                        while (i < n) {
                            if (source[i] == '"' && i + 2 < n && source[i + 1] == '"' && source[i + 2] == '"') {
                                out.append("   ")
                                i += 3
                                break
                            }
                            out.append(if (source[i] == '\n') '\n' else ' ')
                            i++
                        }
                    }
                    ch == '"' -> {
                        out.append(' ')
                        i++
                        while (i < n) {
                            val c = source[i]
                            if (c == '\\' && i + 1 < n) {
                                out.append("  ")
                                i += 2
                            } else if (c == '"') {
                                out.append(' ')
                                i++
                                break
                            } else {
                                out.append(if (c == '\n') '\n' else ' ')
                                i++
                            }
                        }
                    }
                    ch == '\'' -> {
                        out.append(' ')
                        i++
                        while (i < n) {
                            val c = source[i]
                            if (c == '\\' && i + 1 < n) {
                                out.append("  ")
                                i += 2
                            } else if (c == '\'') {
                                out.append(' ')
                                i++
                                break
                            } else {
                                out.append(if (c == '\n') '\n' else ' ')
                                i++
                            }
                        }
                    }
                    else -> {
                        out.append(ch)
                        i++
                    }
                }
            }
            return out.toString()
        }
    }
}
