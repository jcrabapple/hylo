package app.pixelmark.hylo.ui.chat

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.R
import app.pixelmark.hylo.core.designsystem.component.AgentPolygonBadge
import app.pixelmark.hylo.core.designsystem.component.AgentShapeId
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal enum class ModelProviderBrand(val displayName: String) {
    GEMINI("Gemini"),
    ANTHROPIC("Anthropic"),
    OPENAI("OpenAI"),
    NOUS("Nous"),
    XAI("xAI"),
    DEEPSEEK("DeepSeek"),
    MISTRAL("Mistral"),
    META("Meta"),
    QWEN("Qwen"),
    OLLAMA("Ollama"),
    OPENROUTER("OpenRouter"),
    GENERIC("Custom"),
    ;

    fun accentColor(isDark: Boolean): Color = when (this) {
        GEMINI -> if (isDark) Color(0xFF60A5FA) else Color(0xFF2563EB)
        ANTHROPIC -> if (isDark) Color(0xFFE07A5F) else Color(0xFFC2410C)
        OPENAI -> if (isDark) Color(0xFF34D399) else Color(0xFF059669)
        NOUS -> if (isDark) Color(0xFFA78BFA) else Color(0xFF7C3AED)
        XAI -> if (isDark) Color(0xFFE5E7EB) else Color(0xFF1F2937)
        DEEPSEEK -> if (isDark) Color(0xFF38BDF8) else Color(0xFF0284C7)
        MISTRAL -> if (isDark) Color(0xFFF59E0B) else Color(0xFFD97706)
        META -> if (isDark) Color(0xFF60A5FA) else Color(0xFF1D4ED8)
        QWEN -> if (isDark) Color(0xFF818CF8) else Color(0xFF4F46E5)
        OLLAMA -> if (isDark) Color(0xFFD1D5DB) else Color(0xFF374151)
        OPENROUTER -> if (isDark) Color(0xFF2DD4BF) else Color(0xFF0D9488)
        GENERIC -> if (isDark) Color(0xFFA1A6B3) else Color(0xFF4B5563)
    }
}

private val PROVIDER_TOKEN_SPLIT_REGEX = Regex("""[/:\-_\s.]+""")
private val OPENAI_O_SERIES_REGEX = Regex("""^o[134]$""")

internal fun resolveModelProviderBrand(
    modelLabel: String,
    activeProviderSlug: String,
): ModelProviderBrand {
    val modelTokens = modelLabel
        .trim()
        .lowercase(Locale.ROOT)
        .split(PROVIDER_TOKEN_SPLIT_REGEX)
        .filter { it.isNotEmpty() }

    for (token in modelTokens) {
        when {
            token == "anthropic" || token == "claude" -> return ModelProviderBrand.ANTHROPIC
            token == "gemini" || token == "google" || token == "gemma" -> return ModelProviderBrand.GEMINI
            token == "openai" || token == "gpt" || token == "chatgpt" || OPENAI_O_SERIES_REGEX.matches(token) ->
                return ModelProviderBrand.OPENAI
            token == "nous" || token == "nousresearch" || token == "hermes" -> return ModelProviderBrand.NOUS
            token == "xai" || token == "grok" -> return ModelProviderBrand.XAI
            token == "deepseek" -> return ModelProviderBrand.DEEPSEEK
            token == "mistral" || token == "codestral" || token == "mixtral" || token == "pixtral" ->
                return ModelProviderBrand.MISTRAL
            token == "meta" || token == "llama" -> return ModelProviderBrand.META
            token == "qwen" || token == "qwq" -> return ModelProviderBrand.QWEN
            token == "ollama" -> return ModelProviderBrand.OLLAMA
        }
    }

    val cleanSlug = activeProviderSlug.trim().lowercase(Locale.ROOT)
    return when {
        cleanSlug.isEmpty() -> ModelProviderBrand.GENERIC
        cleanSlug == "anthropic" || cleanSlug.contains("anthropic") -> ModelProviderBrand.ANTHROPIC
        cleanSlug in setOf("gemini", "google", "google_ai", "vertex") -> ModelProviderBrand.GEMINI
        cleanSlug in setOf("openai", "azure", "codex") -> ModelProviderBrand.OPENAI
        cleanSlug in setOf("nous", "nous_portal", "nousresearch") -> ModelProviderBrand.NOUS
        cleanSlug in setOf("xai", "x-ai", "grok") -> ModelProviderBrand.XAI
        cleanSlug == "deepseek" -> ModelProviderBrand.DEEPSEEK
        cleanSlug == "mistral" -> ModelProviderBrand.MISTRAL
        cleanSlug in setOf("ollama", "lmstudio", "local") -> ModelProviderBrand.OLLAMA
        cleanSlug == "openrouter" -> ModelProviderBrand.OPENROUTER
        else -> ModelProviderBrand.GENERIC
    }
}

@Composable
internal fun BotAvatarWithProviderBadge(
    displayName: String,
    shapeId: AgentShapeId,
    seedColorArgb: Int?,
    brand: ModelProviderBrand,
    isRunning: Boolean,
    modifier: Modifier = Modifier,
    avatarSize: Dp = 36.dp,
    badgeSize: Dp = 16.dp,
    showProviderBadge: Boolean = true,
    badgeTestTag: String? = null,
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.surface.luminance() < 0.5f
    val (containerColor, contentColor) = rememberAgentAvatarColors(
        seedColorArgb = seedColorArgb,
        fallbackContainer = colorScheme.primaryContainer,
        fallbackContent = colorScheme.onPrimaryContainer,
    )
    val monogram = displayName.trim().take(1).uppercase(Locale.ROOT).ifEmpty { "H" }

    Box(
        modifier = modifier.size(avatarSize),
        contentAlignment = Alignment.Center,
    ) {
        AgentPolygonBadge(
            shapeId = shapeId,
            monogram = null,
            active = isRunning,
            visualSize = avatarSize,
            containerColor = containerColor,
            contentColor = contentColor,
        )
        Text(
            text = monogram,
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = contentColor,
            maxLines = 1,
        )

        if (showProviderBadge) {
            val providerDescription = stringResource(R.string.chat_provider_brand_cd, brand.displayName)
            val badgeModifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = 2.dp, y = 2.dp)
                .size(badgeSize)
                .clip(CircleShape)
                .background(colorScheme.surface)
                .padding(1.5.dp)
                .clip(CircleShape)
                .background(colorScheme.surfaceContainerHighest)
                .semantics(mergeDescendants = true) {
                    contentDescription = providerDescription
                }
                .then(
                    if (!badgeTestTag.isNullOrBlank()) {
                        Modifier.testTag(badgeTestTag)
                    } else {
                        Modifier
                    },
                )
            Box(
                modifier = badgeModifier,
                contentAlignment = Alignment.Center,
            ) {
                ProviderLogoGlyph(
                    brand = brand,
                    tint = brand.accentColor(isDark = isDark),
                    modifier = Modifier.size((badgeSize - 6.dp).coerceAtLeast(8.dp)),
                )
            }
        }
    }
}

@Composable
internal fun ProviderLogoGlyph(
    brand: ModelProviderBrand,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w / 2f
        val cy = h / 2f
        val minDim = minOf(w, h)
        val stroke = (minDim * 0.14f).coerceAtLeast(1.3f)

        when (brand) {
            ModelProviderBrand.GEMINI -> {
                val r = minDim * 0.48f
                val path = Path().apply {
                    moveTo(cx, cy - r)
                    quadraticTo(cx, cy, cx + r, cy)
                    quadraticTo(cx, cy, cx, cy + r)
                    quadraticTo(cx, cy, cx - r, cy)
                    quadraticTo(cx, cy, cx, cy - r)
                    close()
                }
                drawPath(path = path, color = tint, style = Fill)
            }

            ModelProviderBrand.ANTHROPIC -> {
                val rOuter = minDim * 0.46f
                val rInner = minDim * 0.13f
                for (i in 0 until 8) {
                    val angle = (i * 45.0) * (PI / 180.0)
                    val len = if (i % 2 == 0) rOuter else rOuter * 0.78f
                    drawLine(
                        color = tint,
                        start = Offset(
                            cx + (rInner * cos(angle)).toFloat(),
                            cy + (rInner * sin(angle)).toFloat(),
                        ),
                        end = Offset(
                            cx + (len * cos(angle)).toFloat(),
                            cy + (len * sin(angle)).toFloat(),
                        ),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round,
                    )
                }
            }

            ModelProviderBrand.OPENAI -> {
                val orbit = minDim * 0.2f
                val ringR = minDim * 0.22f
                val s = stroke * 0.9f
                for (i in 0 until 6) {
                    val angle = (i * 60.0) * (PI / 180.0)
                    val center = Offset(
                        cx + (orbit * cos(angle)).toFloat(),
                        cy + (orbit * sin(angle)).toFloat(),
                    )
                    drawCircle(
                        color = tint,
                        radius = ringR,
                        center = center,
                        style = Stroke(width = s),
                    )
                }
            }

            ModelProviderBrand.NOUS -> {
                val outerR = minDim * 0.46f
                val ringR = minDim * 0.24f
                val diamond = Path().apply {
                    moveTo(cx, cy - outerR)
                    lineTo(cx + outerR * 0.3f, cy)
                    lineTo(cx, cy + outerR)
                    lineTo(cx - outerR * 0.3f, cy)
                    close()
                }
                drawPath(path = diamond, color = tint, style = Fill)
                drawCircle(
                    color = tint,
                    radius = ringR,
                    center = Offset(cx, cy),
                    style = Stroke(width = stroke),
                )
            }

            ModelProviderBrand.XAI -> {
                val r = minDim * 0.38f
                drawCircle(
                    color = tint,
                    radius = r,
                    center = Offset(cx, cy),
                    style = Stroke(width = stroke),
                )
                drawLine(
                    color = tint,
                    start = Offset(cx - r * 0.72f, cy + r * 0.72f),
                    end = Offset(cx + r * 0.72f, cy - r * 0.72f),
                    strokeWidth = stroke * 1.15f,
                    cap = StrokeCap.Round,
                )
            }

            ModelProviderBrand.DEEPSEEK -> {
                val arc = Path().apply {
                    moveTo(w * 0.14f, h * 0.65f)
                    cubicTo(w * 0.28f, h * 0.18f, w * 0.72f, h * 0.22f, w * 0.86f, h * 0.56f)
                    cubicTo(w * 0.70f, h * 0.82f, w * 0.36f, h * 0.80f, w * 0.24f, h * 0.62f)
                }
                drawPath(
                    path = arc,
                    color = tint,
                    style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
                drawCircle(color = tint, radius = minDim * 0.1f, center = Offset(cx + minDim * 0.08f, cy - minDim * 0.04f))
            }

            ModelProviderBrand.MISTRAL -> {
                val barH = minDim * 0.2f
                val corner = CornerRadius(barH * 0.35f, barH * 0.35f)
                // Top: left + right blocks
                drawRoundRect(tint, Offset(w * 0.10f, h * 0.16f), Size(w * 0.24f, barH), corner)
                drawRoundRect(tint, Offset(w * 0.66f, h * 0.16f), Size(w * 0.24f, barH), corner)
                // Middle: continuous bridge
                drawRoundRect(tint, Offset(w * 0.10f, cy - barH / 2f), Size(w * 0.80f, barH), corner)
                // Bottom: left + right legs
                drawRoundRect(tint, Offset(w * 0.10f, h * 0.84f - barH), Size(w * 0.24f, barH), corner)
                drawRoundRect(tint, Offset(w * 0.66f, h * 0.84f - barH), Size(w * 0.24f, barH), corner)
            }

            ModelProviderBrand.META -> {
                val loop = Path().apply {
                    moveTo(cx, cy)
                    cubicTo(w * 0.28f, h * 0.14f, w * 0.08f, h * 0.35f, w * 0.12f, cy)
                    cubicTo(w * 0.16f, h * 0.72f, w * 0.36f, h * 0.76f, cx, cy)
                    cubicTo(w * 0.64f, h * 0.24f, w * 0.84f, h * 0.28f, w * 0.88f, cy)
                    cubicTo(w * 0.92f, h * 0.65f, w * 0.72f, h * 0.86f, cx, cy)
                }
                drawPath(
                    path = loop,
                    color = tint,
                    style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }

            ModelProviderBrand.QWEN -> {
                val r = minDim * 0.36f
                drawCircle(
                    color = tint,
                    radius = r,
                    center = Offset(cx - minDim * 0.04f, cy - minDim * 0.04f),
                    style = Stroke(width = stroke),
                )
                drawLine(
                    color = tint,
                    start = Offset(cx + minDim * 0.06f, cy + minDim * 0.06f),
                    end = Offset(cx + minDim * 0.40f, cy + minDim * 0.40f),
                    strokeWidth = stroke * 1.15f,
                    cap = StrokeCap.Round,
                )
            }

            ModelProviderBrand.OLLAMA -> {
                val r = minDim * 0.36f
                drawCircle(
                    color = tint,
                    radius = r,
                    center = Offset(cx, cy + minDim * 0.04f),
                    style = Stroke(width = stroke),
                )
                drawCircle(color = tint, radius = minDim * 0.11f, center = Offset(cx, cy + minDim * 0.04f))
            }

            ModelProviderBrand.OPENROUTER -> {
                val left = Offset(w * 0.22f, cy)
                val topRight = Offset(w * 0.78f, h * 0.24f)
                val bottomRight = Offset(w * 0.78f, h * 0.76f)
                drawLine(tint, left, topRight, strokeWidth = stroke, cap = StrokeCap.Round)
                drawLine(tint, left, bottomRight, strokeWidth = stroke, cap = StrokeCap.Round)
                val nodeR = minDim * 0.13f
                drawCircle(tint, radius = nodeR, center = left)
                drawCircle(tint, radius = nodeR, center = topRight)
                drawCircle(tint, radius = nodeR, center = bottomRight)
            }

            ModelProviderBrand.GENERIC -> {
                drawCircle(
                    color = tint,
                    radius = minDim * 0.36f,
                    center = Offset(cx, cy),
                    style = Stroke(width = stroke),
                )
                drawCircle(
                    color = tint,
                    radius = minDim * 0.12f,
                    center = Offset(cx, cy),
                )
            }
        }
    }
}
