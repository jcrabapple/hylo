package app.pixelmark.hylo.core.genui.parser

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import app.pixelmark.hylo.core.genui.model.ActionButtonSpec
import app.pixelmark.hylo.core.genui.model.CalcChartSeriesFormulaSpec
import app.pixelmark.hylo.core.genui.model.CalcChartSpec
import app.pixelmark.hylo.core.genui.model.CalcInputSpec
import app.pixelmark.hylo.core.genui.model.CalcOutputSpec
import app.pixelmark.hylo.core.genui.model.CalendarEventSpec
import app.pixelmark.hylo.core.genui.model.CalendarWeekDaySpec
import app.pixelmark.hylo.core.genui.model.ChartKind
import app.pixelmark.hylo.core.genui.model.ChartSeriesSpec
import app.pixelmark.hylo.core.genui.model.ChecklistItemSpec
import app.pixelmark.hylo.core.genui.model.ChecklistItemState
import app.pixelmark.hylo.core.genui.model.FlipCardSpec
import app.pixelmark.hylo.core.genui.model.FlowChipSpec
import app.pixelmark.hylo.core.genui.model.FlowDirection
import app.pixelmark.hylo.core.genui.model.FlowGroupSpec
import app.pixelmark.hylo.core.genui.model.FlowNodeSpec
import app.pixelmark.hylo.core.genui.model.FormFieldKind
import app.pixelmark.hylo.core.genui.model.FormFieldSpec
import app.pixelmark.hylo.core.genui.model.FormOptionSpec
import app.pixelmark.hylo.core.genui.model.GenUiAlign
import app.pixelmark.hylo.core.genui.model.GenUiBlock
import app.pixelmark.hylo.core.genui.model.GenUiNumberFormatter
import app.pixelmark.hylo.core.genui.model.GenUiTabSpec
import app.pixelmark.hylo.core.genui.model.GenUiTone
import app.pixelmark.hylo.core.genui.model.ImageSlideSpec
import app.pixelmark.hylo.core.genui.model.KpiFigure
import app.pixelmark.hylo.core.genui.model.LayerSlabSpec
import app.pixelmark.hylo.core.genui.model.ListRowSpec
import app.pixelmark.hylo.core.genui.model.ParsedGenUiBoard
import app.pixelmark.hylo.core.genui.model.ProgressSegmentSpec
import app.pixelmark.hylo.core.genui.model.ProgressShape
import app.pixelmark.hylo.core.genui.model.ProgressThresholdSpec
import app.pixelmark.hylo.core.genui.model.ScatterPointSpec
import app.pixelmark.hylo.core.genui.model.SimPileSpec
import app.pixelmark.hylo.core.genui.model.SimTimeSpec
import app.pixelmark.hylo.core.genui.model.SimViewKind
import app.pixelmark.hylo.core.genui.model.SourceItemSpec
import app.pixelmark.hylo.core.genui.model.StepWalkthroughItemSpec
import app.pixelmark.hylo.core.genui.model.StreakDaySpec
import app.pixelmark.hylo.core.genui.model.StructuredTableCell
import app.pixelmark.hylo.core.genui.model.StructuredTableRow
import app.pixelmark.hylo.core.genui.model.TableAggregateOp
import app.pixelmark.hylo.core.genui.model.TableAggregateSpec
import app.pixelmark.hylo.core.genui.model.TableColumnKind
import app.pixelmark.hylo.core.genui.model.TableColumnSpec
import app.pixelmark.hylo.core.genui.model.TableSourceChip
import app.pixelmark.hylo.core.genui.model.TileCardSpec
import app.pixelmark.hylo.core.genui.model.TimelineGroupSpec
import app.pixelmark.hylo.core.genui.model.TimelineStopSpec
import app.pixelmark.hylo.core.genui.model.UpNextItemSpec
import app.pixelmark.hylo.core.genui.model.WaterfallPointSpec
import app.pixelmark.hylo.core.genui.safety.GenUiSafetyFilter
import app.pixelmark.hylo.core.protocol.GenUiBoardLink
import app.pixelmark.hylo.core.protocol.GenUiBoardResponse
import app.pixelmark.hylo.core.protocol.GenUiFollowUp
import app.pixelmark.hylo.core.protocol.HyloJson
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/**
 * Tolerant JSON-to-AST parser for all `hermes-genui` block types (`W2-D7`, `W2-D10`).
 *
 * - Never throws on malformed fields, missing keys, or non-finite numbers.
 * - Unknown block types become [GenUiBlock.Unsupported] so `GenUiBoardRepository` can invoke
 *   `/markdown` fallback cleanly.
 * - Filters all URLs through [GenUiSafetyFilter.sanitizeHttpUrl] (`http://` and `https://` only)
 *   and all interactive `run`/`ask` messages through [GenUiSafetyFilter.sanitizePromptToRun].
 */
object GenUiBlockParser {
    private const val MAX_CONTAINER_DEPTH = 6
    private const val MAX_RESPONSE_BLOCKS = 64
    private const val MAX_TAB_CHILDREN = 24
    private const val MAX_CHART_POINTS = 200
    private const val SLIDER_BOUND_ABS = 1e12
    private const val SLIDER_MAX_SPAN = 1e12
    private val DATE_DISPLAY_FMT = DateTimeFormatter.ofPattern("EEE d MMM", Locale.US)
    private val DAY_SHORT_FMT = DateTimeFormatter.ofPattern("EEE", Locale.US)
    private val ACCESSED_DATE_REGEX = Regex("""(\d{4}-\d{2}-\d{2})""")
    private val SLUG_REGEX = Regex("^[a-z][a-z0-9_-]{0,23}$")

    fun parseResponse(response: GenUiBoardResponse): ParsedGenUiBoard {
        val diagnostics = mutableListOf<String>()
        val checklistOccurrences = mutableMapOf<String, Int>()
        val boardAlign = GenUiAlign.fromRaw(response.align)
        val boardTextAlign = GenUiAlign.fromRaw(response.textAlign)
        val parsedBlocks = response.blocks.take(MAX_RESPONSE_BLOCKS).mapIndexedNotNull { index, raw ->
            parseOne(
                element = raw,
                path = index.toString(),
                depth = 0,
                inheritedAlign = boardAlign,
                inheritedTextAlign = boardTextAlign,
                diagnostics = diagnostics,
                checklistOccurrences = checklistOccurrences,
            )
        }
        val safeLinks = response.links
            .orEmpty()
            .mapNotNull { link ->
                val normId = GenUiDirectiveParser.normalizeBlockId(link.id) ?: return@mapNotNull null
                GenUiBoardLink(
                    id = normId,
                    note = GenUiSafetyFilter.cleanDisplayText(link.note, maxLength = 80).ifEmpty { null },
                )
            }
            .distinctBy { it.id }
            .take(3)

        val safeFollowUps = response.followUps
            .orEmpty()
            .mapNotNull { item ->
                val label = GenUiSafetyFilter.cleanDisplayText(item.label, maxLength = 160)
                val safeRun = GenUiSafetyFilter.sanitizePromptToRun(item.run)
                if (label.isEmpty() || safeRun == null) {
                    diagnostics += "Dropped unsafe or incomplete follow_up '${item.label}'."
                    null
                } else {
                    GenUiFollowUp(label = label, run = safeRun)
                }
            }
            .take(4)

        return ParsedGenUiBoard(
            blocks = parsedBlocks,
            version = (response.version ?: 1).coerceAtLeast(1),
            updatedAt = GenUiSafetyFilter.cleanDisplayText(response.updatedAt, maxLength = 40).ifEmpty { null },
            links = safeLinks,
            followUps = safeFollowUps,
            align = boardAlign,
            textAlign = boardTextAlign,
            diagnostics = diagnostics,
        )
    }

    fun parseJson(
        rawJson: String,
        json: Json = HyloJson,
    ): ParsedGenUiBoard {
        val root = runCatching { json.parseToJsonElement(rawJson) }.getOrNull()
            ?: return ParsedGenUiBoard(
                blocks = emptyList(),
                diagnostics = listOf("Malformed top-level JSON."),
            )
        return when (root) {
            is JsonObject -> {
                if (root["blocks"] is JsonArray && root["type"] !is JsonPrimitive) {
                    val decoded = runCatching {
                        json.decodeFromJsonElement(GenUiBoardResponse.serializer(), root)
                    }.getOrNull()
                    if (decoded != null) {
                        parseResponse(decoded)
                    } else {
                        parseResponse(GenUiBoardResponse(blocks = (root["blocks"] as JsonArray).toList()))
                    }
                } else {
                    parseResponse(GenUiBoardResponse(blocks = listOf(root)))
                }
            }
            is JsonArray -> parseResponse(GenUiBoardResponse(blocks = root.toList()))
            else -> ParsedGenUiBoard(blocks = emptyList(), diagnostics = listOf("Unsupported root JSON shape."))
        }
    }

    private fun parseOne(
        element: JsonElement,
        path: String,
        depth: Int,
        inheritedAlign: GenUiAlign?,
        inheritedTextAlign: GenUiAlign?,
        diagnostics: MutableList<String>,
        checklistOccurrences: MutableMap<String, Int> = mutableMapOf(),
    ): GenUiBlock? {
        if (depth > MAX_CONTAINER_DEPTH) {
            diagnostics += "$path: exceeded max container depth $MAX_CONTAINER_DEPTH."
            return null
        }
        val obj = element as? JsonObject ?: run {
            diagnostics += "$path: expected JSON object block."
            return null
        }
        val rawType = obj.str("type", maxLength = 64)?.lowercase() ?: run {
            diagnostics += "$path: missing block type."
            return null
        }
        val align = GenUiAlign.fromRaw(obj.rawStr("align")) ?: inheritedAlign
        val textAlign = GenUiAlign.fromRaw(obj.rawStr("text_align")) ?: inheritedTextAlign

        return when (rawType) {
            "heading" -> parseHeading(obj, path, align, textAlign, diagnostics)
            "text" -> parseText(obj, path, align, textAlign, diagnostics)
            "callout" -> parseCallout(obj, path, align, textAlign, diagnostics)
            "divider" -> GenUiBlock.Divider(
                label = obj.firstText("label", "text", maxLength = 60),
                path = path,
                align = align,
                textAlign = textAlign,
            )
            "badge" -> parseBadge(obj, path, align, textAlign, diagnostics)
            "stat" -> parseStat(obj, path, align, textAlign, diagnostics)
            "bar" -> parseBar(obj, path, align, textAlign, diagnostics)
            "link" -> parseLink(obj, path, align, textAlign, diagnostics)
            "button" -> parseButton(obj, path, align, textAlign, diagnostics)
            "image" -> parseSingleImage(obj, path, align, textAlign, diagnostics)
            "section" -> parseSection(obj, path, depth, align, textAlign, diagnostics, checklistOccurrences)
            "tabs" -> parseTabs(obj, path, depth, align, textAlign, diagnostics, checklistOccurrences)
            "row" -> parseContainerChildren(obj, path, depth, align, textAlign, diagnostics, maxChildren = 6, checklistOccurrences = checklistOccurrences)
                ?.let { GenUiBlock.Row(children = it, path = path, align = align, textAlign = textAlign) }
            "columns" -> parseContainerChildren(obj, path, depth, align, textAlign, diagnostics, maxChildren = 4, checklistOccurrences = checklistOccurrences)
                ?.let { GenUiBlock.Columns(children = it, path = path, align = align, textAlign = textAlign) }
            "grid" -> parseContainerChildren(obj, path, depth, align, textAlign, diagnostics, maxChildren = 12, checklistOccurrences = checklistOccurrences)
                ?.let {
                    GenUiBlock.Grid(
                        children = it,
                        requestedColumns = obj.int("columns")?.coerceIn(1, 4),
                        path = path,
                        align = align,
                        textAlign = textAlign,
                    )
                }
            "include" -> parseInclude(obj, path, align, textAlign, diagnostics)
            "source" -> parseSource(obj, path, align, textAlign, diagnostics)
            "kpis" -> parseKpis(obj, path, align, textAlign, diagnostics)
            "list" -> parseList(obj, path, align, textAlign, diagnostics)
            "table" -> parseTable(obj, path, align, textAlign, diagnostics)
            "chart" -> parseChart(obj, path, align, textAlign, diagnostics)
            "heatmap" -> parseHeatmap(obj, path, align, textAlign, diagnostics)
            "progress" -> parseProgress(obj, path, align, textAlign, diagnostics)
            "streak" -> parseStreak(obj, path, align, textAlign, diagnostics)
            "timeline" -> parseTimeline(obj, path, align, textAlign, diagnostics)
            "calendar" -> parseCalendar(obj, path, align, textAlign, diagnostics)
            "upnext" -> parseUpNext(obj, path, align, textAlign, diagnostics)
            "weather" -> parseWeather(obj, path, align, textAlign, diagnostics)
            "flow" -> parseFlow(obj, path, align, textAlign, diagnostics)
            "steps" -> parseSteps(obj, path, align, textAlign, diagnostics)
            "layers" -> parseLayers(obj, path, align, textAlign, diagnostics)
            "flip" -> parseFlip(obj, path, align, textAlign, diagnostics)
            "images" -> parseImages(obj, path, align, textAlign, diagnostics)
            "checklist" -> parseChecklist(obj, path, align, textAlign, diagnostics, checklistOccurrences)
            "actions" -> parseActions(obj, path, align, textAlign, diagnostics)
            "tiles" -> parseTiles(obj, path, align, textAlign, diagnostics)
            "form" -> parseForm(obj, path, align, textAlign, diagnostics)
            "calculator" -> parseCalculator(obj, path, align, textAlign, diagnostics)
            "simulate" -> parseSimulate(obj, path, align, textAlign, diagnostics)
            else -> {
                diagnostics += "$path: unsupported block type '$rawType'."
                GenUiBlock.Unsupported(
                    rawType = rawType,
                    path = path,
                    align = align,
                    textAlign = textAlign,
                )
            }
        }
    }

    private fun parseHeading(
        obj: JsonObject,
        path: String,
        align: GenUiAlign?,
        textAlign: GenUiAlign?,
        diagnostics: MutableList<String>,
    ): GenUiBlock? {
        val text = obj.firstText("text", "title", "label", maxLength = 240)
            ?: return drop(diagnostics, path, "heading needs text")
        val level = (obj.int("level") ?: 2).coerceIn(1, 4)
        return GenUiBlock.Heading(text = text, level = level, path = path, align = align, textAlign = textAlign)
    }

    private fun parseText(
        obj: JsonObject,
        path: String,
        align: GenUiAlign?,
        textAlign: GenUiAlign?,
        diagnostics: MutableList<String>,
    ): GenUiBlock? {
        val text = obj.firstText("text", "body", "content", maxLength = 4000, singleLine = false)
            ?: return drop(diagnostics, path, "text needs text")
        val muted = obj.rawStr("tone")?.trim()?.equals("muted", ignoreCase = true) == true
        return GenUiBlock.Text(text = text, muted = muted, path = path, align = align, textAlign = textAlign)
    }

    private fun parseCallout(
        obj: JsonObject,
        path: String,
        align: GenUiAlign?,
        textAlign: GenUiAlign?,
        diagnostics: MutableList<String>,
    ): GenUiBlock? {
        val text = obj.firstText("text", "body", maxLength = 1500, singleLine = false)
            ?: return drop(diagnostics, path, "callout needs text")
        val title = obj.firstText("title", "label", maxLength = 120)
        val tone = GenUiTone.fromRaw(obj.rawStr("tone") ?: obj.rawStr("kind"), defaultTone = GenUiTone.INFO)
        return GenUiBlock.Callout(
            text = text,
            title = title,
            tone = tone,
            path = path,
            align = align,
            textAlign = textAlign,
        )
    }

    private fun parseBadge(
        obj: JsonObject,
        path: String,
        align: GenUiAlign?,
        textAlign: GenUiAlign?,
        diagnostics: MutableList<String>,
    ): GenUiBlock? {
        val text = obj.firstText("text", "label", maxLength = 80)
            ?: return drop(diagnostics, path, "badge needs text")
        val tone = GenUiTone.fromRaw(obj.rawStr("tone"), defaultTone = GenUiTone.ACCENT)
        return GenUiBlock.Badge(text = text, tone = tone, path = path, align = align, textAlign = textAlign)
    }

    private fun parseStat(
        obj: JsonObject,
        path: String,
        align: GenUiAlign?,
        textAlign: GenUiAlign?,
        diagnostics: MutableList<String>,
    ): GenUiBlock? {
        val figure = parseKpiFigure(obj) ?: return drop(diagnostics, path, "stat needs label and value")
        return GenUiBlock.Stat(figure = figure, path = path, align = align, textAlign = textAlign)
    }

    private fun parseBar(
        obj: JsonObject,
        path: String,
        align: GenUiAlign?,
        textAlign: GenUiAlign?,
        diagnostics: MutableList<String>,
    ): GenUiBlock? {
        val label = obj.firstText("label", "title", maxLength = 120)
            ?: return drop(diagnostics, path, "bar needs label")
        if (!obj.containsKey("value")) return drop(diagnostics, path, "bar needs value")
        val valueElement = obj["value"]
        val value = if (valueElement == null || valueElement is JsonNull) {
            null
        } else {
            obj.finiteDouble("value") ?: return drop(diagnostics, path, "bar needs numeric or null value")
        }
        val max = (obj.finiteDouble("max") ?: 100.0).takeIf { it > 0.0 } ?: 100.0
        val unit = obj.str("unit", maxLength = 20)
        val tone = GenUiTone.fromRaw(obj.rawStr("tone"), defaultTone = GenUiTone.ACCENT)
        return GenUiBlock.Bar(
            label = label,
            value = value,
            max = max,
            unit = unit,
            tone = tone,
            path = path,
            align = align,
            textAlign = textAlign,
        )
    }

    private fun parseLink(
        obj: JsonObject,
        path: String,
        align: GenUiAlign?,
        textAlign: GenUiAlign?,
        diagnostics: MutableList<String>,
    ): GenUiBlock? {
        val safeUrl = GenUiSafetyFilter.sanitizeHttpUrl(obj.rawStr("url") ?: obj.rawStr("href"))
            ?: return drop(diagnostics, path, "link needs safe http(s) url")
        val label = obj.firstText("text", "label", "title", maxLength = 160) ?: safeUrl
        val note = obj.str("note", maxLength = 160)
        return GenUiBlock.Link(
            label = label,
            url = safeUrl,
            note = note,
            path = path,
            align = align,
            textAlign = textAlign,
        )
    }

    private fun parseButton(
        obj: JsonObject,
        path: String,
        align: GenUiAlign?,
        textAlign: GenUiAlign?,
        diagnostics: MutableList<String>,
    ): GenUiBlock? {
        val label = obj.firstText("label", "text", maxLength = 120)
            ?: return drop(diagnostics, path, "button needs label")
        val rawRun = obj.rawStr("run") ?: obj.rawStr("ask") ?: obj.rawStr("message")
        if (rawRun != null && GenUiSafetyFilter.actsBeforeTheModel(rawRun)) {
            return drop(diagnostics, path, "button run rejected by prompt safety filter")
        }
        val safeRun = GenUiSafetyFilter.sanitizePromptToRun(rawRun)
        val safeUrl = GenUiSafetyFilter.sanitizeHttpUrl(obj.rawStr("url") ?: obj.rawStr("href"))
        if (safeRun == null && safeUrl == null) {
            return drop(diagnostics, path, "button needs safe run or http(s) url")
        }
        return GenUiBlock.Button(
            label = label,
            run = safeRun,
            url = safeUrl,
            path = path,
            align = align,
            textAlign = textAlign,
        )
    }

    private fun parseSingleImage(
        obj: JsonObject,
        path: String,
        align: GenUiAlign?,
        textAlign: GenUiAlign?,
        diagnostics: MutableList<String>,
    ): GenUiBlock? {
        val safeUrl = sequenceOf("url", "src", "image")
            .mapNotNull { GenUiSafetyFilter.sanitizeHttpUrl(obj.rawStr(it)) }
            .firstOrNull()
        val caption = obj.firstText("caption", "title", maxLength = 160)
        val alt = obj.firstText("alt", "caption", maxLength = 160)
        val source = obj.str("source", maxLength = 80)
        if (safeUrl == null && caption == null) {
            return drop(diagnostics, path, "image needs safe http(s) url")
        }
        return GenUiBlock.Image(
            url = safeUrl,
            caption = caption,
            alt = alt,
            source = source,
            path = path,
            align = align,
            textAlign = textAlign,
        )
    }

    private fun parseSection(
        obj: JsonObject,
        path: String,
        depth: Int,
        align: GenUiAlign?,
        textAlign: GenUiAlign?,
        diagnostics: MutableList<String>,
        checklistOccurrences: MutableMap<String, Int>,
    ): GenUiBlock? {
        val children = parseContainerChildren(obj, path, depth, align, textAlign, diagnostics, maxChildren = 24, checklistOccurrences = checklistOccurrences)
            ?: return null
        val title = obj.firstText("title", "label", maxLength = 120) ?: "Details"
        val subtitle = obj.str("subtitle", maxLength = 120)
        val open = obj.bool("open") ?: obj.bool("expanded") ?: false
        return GenUiBlock.Section(
            title = title,
            subtitle = subtitle,
            openByDefault = open,
            children = children,
            stateKey = "section:$path:$title",
            path = path,
            align = align,
            textAlign = textAlign,
        )
    }

    private fun parseTabs(
        obj: JsonObject,
        path: String,
        depth: Int,
        align: GenUiAlign?,
        textAlign: GenUiAlign?,
        diagnostics: MutableList<String>,
        checklistOccurrences: MutableMap<String, Int>,
    ): GenUiBlock? {
        val rawTabs = obj.array("tabs") ?: return drop(diagnostics, path, "tabs needs tabs array")
        val parsedTabs = rawTabs.take(6).mapIndexedNotNull { tabIdx, tabEl ->
            val tabObj = tabEl as? JsonObject ?: return@mapIndexedNotNull null
            val label = tabObj.firstText("label", "title", maxLength = 40) ?: return@mapIndexedNotNull null
            val badge = tabObj.int("badge")?.takeIf { it in 1..999 }
            val rawChildren = tabObj.firstArray("children", "blocks") ?: return@mapIndexedNotNull null
            val children = rawChildren.take(MAX_TAB_CHILDREN).mapIndexedNotNull { childIdx, childEl ->
                parseOne(
                    element = childEl,
                    path = "$path.tabs.$tabIdx.children.$childIdx",
                    depth = depth + 1,
                    inheritedAlign = align,
                    inheritedTextAlign = textAlign,
                    diagnostics = diagnostics,
                    checklistOccurrences = checklistOccurrences,
                )
            }
            if (children.isEmpty()) null else GenUiTabSpec(label = label, badge = badge, children = children)
        }
        if (parsedTabs.isEmpty()) return drop(diagnostics, path, "tabs has no valid tab entries")
        return GenUiBlock.Tabs(
            tabs = parsedTabs,
            stateKey = "tabs:$path:${parsedTabs.joinToString("|") { it.label }}",
            path = path,
            align = align,
            textAlign = textAlign,
        )
    }

    private fun parseContainerChildren(
        obj: JsonObject,
        path: String,
        depth: Int,
        align: GenUiAlign?,
        textAlign: GenUiAlign?,
        diagnostics: MutableList<String>,
        maxChildren: Int,
        checklistOccurrences: MutableMap<String, Int>,
    ): List<GenUiBlock>? {
        val rawChildren = obj.firstArray("children", "blocks", "items")
            ?: return drop(diagnostics, path, "container needs children")
        val parsed = rawChildren.take(maxChildren).mapIndexedNotNull { idx, child ->
            parseOne(
                element = child,
                path = "$path.children.$idx",
                depth = depth + 1,
                inheritedAlign = align,
                inheritedTextAlign = textAlign,
                diagnostics = diagnostics,
                checklistOccurrences = checklistOccurrences,
            )
        }
        return parsed.ifEmpty { drop(diagnostics, path, "container has no valid children") }
    }

    private fun parseInclude(
        obj: JsonObject,
        path: String,
        align: GenUiAlign?,
        textAlign: GenUiAlign?,
        diagnostics: MutableList<String>,
    ): GenUiBlock? {
        val targetId = GenUiDirectiveParser.normalizeBlockId(obj.rawStr("id"))
            ?: return drop(diagnostics, path, "include needs 8-hex board id")
        return GenUiBlock.Include(targetBoardId = targetId, path = path, align = align, textAlign = textAlign)
    }

    private fun parseSource(
        obj: JsonObject,
        path: String,
        align: GenUiAlign?,
        textAlign: GenUiAlign?,
        diagnostics: MutableList<String>,
    ): GenUiBlock? {
        val rawItems = obj.array("items")
        val items = rawItems
            ?.take(32)
            ?.mapNotNull { el ->
                val itemObj = el as? JsonObject ?: return@mapNotNull null
                val label = itemObj.firstText("label", "title", "text", maxLength = 80)
                    ?: return@mapNotNull null
                val safeUrl = GenUiSafetyFilter.sanitizeHttpUrl(itemObj.rawStr("url"))
                val kind = itemObj.str("kind", maxLength = 12)
                    ?.takeIf { it in setOf("web", "file", "tool", "derived") }
                val accessed = itemObj.str("accessed", maxLength = 32)?.let {
                    ACCESSED_DATE_REGEX.find(it)?.groupValues?.getOrNull(1)
                }
                val note = itemObj.str("note", maxLength = 160)
                SourceItemSpec(
                    label = label,
                    url = safeUrl,
                    kind = kind,
                    accessedDate = accessed,
                    note = note,
                )
            }
            .orEmpty()
        val text = obj.firstText("text", "label", maxLength = 200)
        val url = GenUiSafetyFilter.sanitizeHttpUrl(obj.rawStr("url"))
        if (items.isEmpty() && text == null) {
            return drop(diagnostics, path, "source needs text or items")
        }
        return GenUiBlock.Source(
            title = obj.str("title", maxLength = 80),
            text = text,
            url = url,
            items = items,
            path = path,
            align = align,
            textAlign = textAlign,
        )
    }

    private fun parseKpis(
        obj: JsonObject,
        path: String,
        align: GenUiAlign?,
        textAlign: GenUiAlign?,
        diagnostics: MutableList<String>,
    ): GenUiBlock? {
        val rawItems = obj.firstArray("items", "metrics")
            ?: return drop(diagnostics, path, "kpis needs items")
        val parsed = rawItems.take(4).mapNotNull { el ->
            (el as? JsonObject)?.let(::parseKpiFigure)
        }
        if (parsed.isEmpty()) return drop(diagnostics, path, "kpis has no valid figures")
        return GenUiBlock.Kpis(items = parsed, path = path, align = align, textAlign = textAlign)
    }

    private fun parseKpiFigure(obj: JsonObject): KpiFigure? {
        val label = obj.firstText("label", "title", "name", maxLength = 80) ?: return null
        if (!obj.containsKey("value")) return null
        val unit = obj.str("unit", maxLength = 20)
        val valueEl = obj["value"]
        val numericVal = obj.finiteDouble("value")
        val rawStrVal = (valueEl as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.let {
            GenUiSafetyFilter.cleanDisplayText(it, maxLength = 80)
        }
        val displayValue = when {
            valueEl == null || valueEl is JsonNull -> "no data"
            numericVal != null -> GenUiNumberFormatter.formatWithUnit(
                GenUiNumberFormatter.formatNumber(numericVal),
                unit,
            )
            !rawStrVal.isNullOrBlank() -> GenUiNumberFormatter.formatWithUnit(rawStrVal, unit)
            else -> "no data"
        }

        val invertTone = obj.bool("invert_tone") == true
        val changePair = computeKpiDelta(obj, numericVal, unit)
        val deltaText = changePair?.let { (delta, changeUnit) ->
            val arrow = when {
                delta < 0.0 -> "▼ "
                delta > 0.0 -> "▲ "
                else -> ""
            }
            val tenths = BigDecimal.valueOf(abs(delta)).setScale(1, RoundingMode.HALF_UP).toPlainString()
            val sep = if (changeUnit == "pt") " " else ""
            "$arrow$tenths$sep$changeUnit"
        }
        val deltaTone = changePair?.let { (delta, _) ->
            when {
                delta == 0.0 -> GenUiTone.NEUTRAL
                (delta > 0.0) xor invertTone -> GenUiTone.GOOD
                else -> GenUiTone.BAD
            }
        } ?: GenUiTone.NEUTRAL

        val sparkline = obj.array("trend")
            ?.take(60)
            ?.map { pt ->
                when (pt) {
                    is JsonNull -> null
                    is JsonPrimitive -> pt.doubleOrNull?.takeIf { it.isFinite() }
                    else -> null
                }
            }
            ?.takeIf { list -> list.size >= 2 && list.count { it != null } >= 2 }
            .orEmpty()

        return KpiFigure(
            label = label,
            displayValue = displayValue,
            numericValue = numericVal,
            unit = unit,
            deltaText = deltaText,
            deltaTone = deltaTone,
            sparkline = sparkline,
        )
    }

    private fun computeKpiDelta(
        obj: JsonObject,
        numericValue: Double?,
        unit: String?,
    ): Pair<Double, String>? {
        val requestedChangeUnit = obj.str("change_unit", maxLength = 8)?.takeIf { it == "%" || it == "pt" }
        if (obj.containsKey("previous")) {
            val prev = obj.finiteDouble("previous") ?: return null
            val current = numericValue ?: return null
            val resolvedUnit = requestedChangeUnit ?: if (unit == "%") "pt" else "%"
            val rawDelta = if (resolvedUnit == "pt") {
                current - prev
            } else {
                if (prev == 0.0) return null
                ((current - prev) / abs(prev)) * 100.0
            }
            return rawDelta.takeIf { it.isFinite() && abs(it) < 1e15 }?.let { it to resolvedUnit }
        }
        val explicitChange = obj.finiteDouble("change") ?: return null
        val resolvedUnit = requestedChangeUnit ?: "%"
        return explicitChange.takeIf { it.isFinite() && abs(it) < 1e15 }?.let { it to resolvedUnit }
    }

    private fun parseList(
        obj: JsonObject,
        path: String,
        align: GenUiAlign?,
        textAlign: GenUiAlign?,
        diagnostics: MutableList<String>,
    ): GenUiBlock? {
        val rawRows = obj.firstArray("items", "rows")
            ?: return drop(diagnostics, path, "list needs items")
        val items = rawRows.take(20).mapNotNull { rowEl ->
            when (rowEl) {
                is JsonPrimitive -> {
                    val text = GenUiSafetyFilter.cleanDisplayText(rowEl.contentOrNull, maxLength = 160)
                    if (text.isEmpty()) null else ListRowSpec(title = text)
                }
                is JsonObject -> {
                    val title = rowEl.firstText("title", "name", "label", "text", maxLength = 160)
                        ?: return@mapNotNull null
                    val rawRun = rowEl.rawStr("run")
                    if (rawRun != null && GenUiSafetyFilter.actsBeforeTheModel(rawRun)) {
                        diagnostics += "$path: dropped list item with unsafe run command."
                        return@mapNotNull null
                    }
                    val safeRun = GenUiSafetyFilter.sanitizePromptToRun(rawRun)
                    val safeUrl = GenUiSafetyFilter.sanitizeHttpUrl(rowEl.rawStr("url") ?: rowEl.rawStr("href"))
                    val rightVal = extractListRightValue(rowEl)
                    val barVal = rowEl.finiteDouble("bar")?.takeIf { it >= 0.0 }
                    val barMax = (rowEl.finiteDouble("max") ?: 100.0).takeIf { it > 0.0 } ?: 100.0
                    ListRowSpec(
                        title = title,
                        subtitle = rowEl.str("subtitle", maxLength = 160),
                        rightValue = rightVal ?: barVal?.let(GenUiNumberFormatter::formatNumber),
                        barValue = barVal,
                        barMax = barMax,
                        run = safeRun,
                        url = safeUrl,
                    )
                }
                else -> null
            }
        }
        if (items.isEmpty()) return drop(diagnostics, path, "list has no valid items")
        return GenUiBlock.ListBlock(
            title = obj.str("title", maxLength = 120),
            ranked = obj.bool("ranked") == true || obj.bool("ordered") == true,
            items = items,
            path = path,
            align = align,
            textAlign = textAlign,
        )
    }

    private fun extractListRightValue(rowObj: JsonObject): String? {
        for (key in listOf("value", "price", "rating", "score", "meta", "badge")) {
            if (!rowObj.containsKey(key)) continue
            val el = rowObj[key]
            if (el == null || el is JsonNull) return "–"
            val num = rowObj.finiteDouble(key)
            if (num != null) return GenUiNumberFormatter.formatNumber(num)
            val txt = rowObj.str(key, maxLength = 40)
            if (!txt.isNullOrEmpty()) return txt
        }
        return null
    }

    private fun parseTable(
        obj: JsonObject,
        path: String,
        align: GenUiAlign?,
        textAlign: GenUiAlign?,
        diagnostics: MutableList<String>,
    ): GenUiBlock? {
        val caption = obj.firstText("caption", "title", maxLength = 120)
        val rawCols = obj.firstArray("columns", "headers", "header")
        val isStructured = (rawCols != null && rawCols.any { it is JsonObject }) ||
            obj.bool("filterable") == true ||
            obj.containsKey("page") ||
            obj["aggregates"] is JsonArray

        return if (isStructured) {
            parseStructuredTable(obj, caption, path, align, textAlign, diagnostics)
        } else {
            parseLegacyTable(obj, caption, path, align, textAlign, diagnostics)
        }
    }

    private fun parseStructuredTable(
        obj: JsonObject,
        caption: String?,
        path: String,
        align: GenUiAlign?,
        textAlign: GenUiAlign?,
        diagnostics: MutableList<String>,
    ): GenUiBlock? {
        val rawColumns = obj.firstArray("columns", "headers", "header")
            ?: return drop(diagnostics, path, "structured table needs columns")
        val interactive = obj.bool("interactive") == true
        if (interactive) {
            val allTypedIds = rawColumns.mapNotNull { (it as? JsonObject)?.str("id", maxLength = 40) }
            if (allTypedIds.size != rawColumns.size || allTypedIds.distinct().size != allTypedIds.size) {
                return drop(diagnostics, path, "interactive table needs unique id per column object")
            }
        }
        val usedIds = mutableSetOf<String>()
        val columns = rawColumns.take(8).mapIndexed { idx, colEl ->
            val colObj = colEl as? JsonObject
            if (colObj == null) {
                val lbl = (colEl as? JsonPrimitive)?.contentOrNull?.let {
                    GenUiSafetyFilter.cleanDisplayText(it, maxLength = 40)
                }?.ifEmpty { null } ?: "Column ${idx + 1}"
                val id = "c$idx"
                usedIds += id
                TableColumnSpec(id = id, label = lbl)
            } else {
                val label = colObj.firstText("label", "title", "name", maxLength = 40) ?: "Column ${idx + 1}"
                val rawId = colObj.firstText("id", "key", maxLength = 40)
                    ?.replace(Regex("[^A-Za-z0-9_-]+"), "-")
                    ?.lowercase()
                    ?: "c$idx"
                val id = if (usedIds.add(rawId)) rawId else "$rawId-$idx".also { usedIds += it }
                TableColumnSpec(
                    id = id,
                    label = label,
                    kind = TableColumnKind.fromRaw(colObj.rawStr("kind")),
                    align = GenUiAlign.fromRaw(colObj.rawStr("align")),
                    tone = GenUiTone.fromRaw(colObj.rawStr("tone")),
                    max = colObj.finiteDouble("max")?.takeIf { it > 0.0 },
                    unit = colObj.str("unit", maxLength = 12),
                )
            }
        }
        if (columns.isEmpty()) return drop(diagnostics, path, "structured table has no columns")

        val rawRows = obj.firstArray("rows", "data").orEmpty()
        val rows = rawRows.take(30).mapNotNull { rowEl ->
            val cells = linkedMapOf<String, StructuredTableCell>()
            val sources = mutableListOf<TableSourceChip>()
            if (rowEl is JsonObject) {
                sources += readTableSources(rowEl["sources"] ?: rowEl["sourceIds"])
            }
            val valuesSource = if (rowEl is JsonObject && rowEl["cells"] is JsonObject) {
                rowEl["cells"] as JsonObject
            } else {
                rowEl
            }
            columns.forEachIndexed { colIndex, column ->
                val cellRaw: JsonElement? = when (valuesSource) {
                    is JsonObject -> findStructuredCellElement(valuesSource, column)
                    is JsonArray -> valuesSource.getOrNull(colIndex)
                    else -> null
                }
                if (column.kind == TableColumnKind.SOURCES) {
                    sources += readTableSources(cellRaw)
                } else {
                    val parsedCell = readStructuredCell(cellRaw, column)
                    if (parsedCell != null) {
                        cells[column.id] = parsedCell
                    }
                }
            }
            if (cells.isEmpty() && sources.isEmpty()) null else StructuredTableRow(cells = cells, sources = sources)
        }
        if (rows.isEmpty()) return drop(diagnostics, path, "structured table has no rows")

        val aggregates = obj.array("aggregates")
            .orEmpty()
            .take(4)
            .mapIndexedNotNull { idx, aggEl ->
                val aggObj = aggEl as? JsonObject ?: return@mapIndexedNotNull null
                val wantedId = aggObj.firstText("column", "id", maxLength = 40)
                val matchedCol = columns.firstOrNull { it.id.equals(wantedId, ignoreCase = true) }
                    ?: columns.getOrNull(idx)
                    ?: return@mapIndexedNotNull null
                val op = TableAggregateOp.fromRaw(aggObj.rawStr("op"))
                val label = aggObj.str("label", maxLength = 24) ?: matchedCol.label
                TableAggregateSpec(columnId = matchedCol.id, op = op, label = label)
            }

        val initialPage = (obj.int("page") ?: 1).coerceIn(1, 10)
        return GenUiBlock.StructuredTable(
            caption = caption,
            columns = columns,
            rows = rows,
            filterable = obj.bool("filterable") == true,
            interactive = interactive,
            initialPage = initialPage,
            aggregates = aggregates,
            stateKey = "table:$path:${caption.orEmpty()}",
            path = path,
            align = align,
            textAlign = textAlign,
        )
    }

    private fun findStructuredCellElement(valuesObj: JsonObject, column: TableColumnSpec): JsonElement? {
        valuesObj[column.id]?.takeIf { it !is JsonNull }?.let { return it }
        valuesObj[column.label]?.takeIf { it !is JsonNull }?.let { return it }
        val normalizedTarget = column.id
        return valuesObj.entries.firstOrNull { (k, v) ->
            v !is JsonNull && k.replace(Regex("[^A-Za-z0-9_-]+"), "-").lowercase() == normalizedTarget
        }?.value
    }

    private fun readStructuredCell(raw: JsonElement?, column: TableColumnSpec): StructuredTableCell? {
        if (raw == null || raw is JsonNull) return null
        if (raw is JsonObject) {
            val numeric = raw.finiteDouble("value") ?: raw.finiteDouble("number")
            val text = raw.firstText("text", "label", maxLength = 120)
                ?: numeric?.let { formatStructuredCellNumber(it, column) }
                .orEmpty()
            val safeUrl = GenUiSafetyFilter.sanitizeHttpUrl(raw.rawStr("url") ?: raw.rawStr("href"))
            val tone = GenUiTone.fromRaw(raw.rawStr("tone"))
            if (text.isEmpty() && numeric == null) return null
            return StructuredTableCell(
                text = text,
                numericValue = numeric,
                url = safeUrl,
                tone = tone,
            )
        }
        val prim = raw as? JsonPrimitive ?: return null
        if (!prim.isString) {
            val num = prim.doubleOrNull?.takeIf { it.isFinite() }
            if (num != null) {
                return StructuredTableCell(
                    text = formatStructuredCellNumber(num, column),
                    numericValue = num,
                )
            }
            val boolVal = prim.booleanOrNull
            if (boolVal != null) {
                return StructuredTableCell(text = if (boolVal) "Yes" else "No")
            }
        }
        val cleanText = GenUiSafetyFilter.cleanDisplayText(prim.contentOrNull, maxLength = 120)
        if (cleanText.isEmpty()) return null
        if (
            column.kind == TableColumnKind.NUMBER ||
            column.kind == TableColumnKind.CURRENCY ||
            column.kind == TableColumnKind.PERCENT ||
            column.kind == TableColumnKind.BAR
        ) {
            val parsedNum = cleanText.replace(",", "").toDoubleOrNull()?.takeIf { it.isFinite() }
            if (parsedNum != null) {
                return StructuredTableCell(
                    text = formatStructuredCellNumber(parsedNum, column),
                    numericValue = parsedNum,
                )
            }
        }
        return StructuredTableCell(text = cleanText)
    }

    private fun formatStructuredCellNumber(value: Double, column: TableColumnSpec): String =
        when (column.kind) {
            TableColumnKind.CURRENCY -> GenUiNumberFormatter.formatCurrency(value, column.unit)
            TableColumnKind.PERCENT -> "${GenUiNumberFormatter.formatNumber(value)}%"
            else -> GenUiNumberFormatter.formatWithUnit(GenUiNumberFormatter.formatNumber(value), column.unit)
        }

    private fun readTableSources(raw: JsonElement?): List<TableSourceChip> {
        val list = when (raw) {
            is JsonArray -> raw.toList()
            is JsonObject, is JsonPrimitive -> listOf(raw)
            else -> emptyList()
        }
        return list.take(4).mapNotNull { item ->
            when (item) {
                is JsonPrimitive -> {
                    val lbl = GenUiSafetyFilter.cleanDisplayText(item.contentOrNull, maxLength = 40)
                    if (lbl.isEmpty()) null else TableSourceChip(label = lbl)
                }
                is JsonObject -> {
                    val lbl = item.firstText("label", "name", "title", maxLength = 40) ?: return@mapNotNull null
                    val safeUrl = GenUiSafetyFilter.sanitizeHttpUrl(item.rawStr("url"))
                    TableSourceChip(label = lbl, url = safeUrl)
                }
                else -> null
            }
        }
    }

    private fun parseLegacyTable(
        obj: JsonObject,
        caption: String?,
        path: String,
        align: GenUiAlign?,
        textAlign: GenUiAlign?,
        diagnostics: MutableList<String>,
    ): GenUiBlock? {
        val rawRows = obj.firstArray("rows", "data").orEmpty()
        var columnNames = obj.firstArray("columns", "headers", "header")
            ?.map { colEl ->
                when (colEl) {
                    is JsonObject -> colEl.firstText("label", "name", "title", maxLength = 40).orEmpty()
                    is JsonPrimitive -> colEl.asCellString(maxLength = 40)
                    else -> ""
                }
            }
            .orEmpty()
        var rowsToRead: List<JsonElement> = rawRows

        if (columnNames.isEmpty() && rawRows.isNotEmpty()) {
            when (val first = rawRows.first()) {
                is JsonArray -> {
                    columnNames = first.map { (it as? JsonPrimitive)?.asCellString(40).orEmpty() }
                    rowsToRead = rawRows.drop(1)
                }
                is JsonObject -> {
                    columnNames = first.keys.map { GenUiSafetyFilter.cleanDisplayText(it, maxLength = 40) }
                }
                else -> Unit
            }
        }
        columnNames = columnNames.take(8)
        if (columnNames.isEmpty()) return drop(diagnostics, path, "table needs columns")

        val rows = rowsToRead.take(30).mapNotNull { rowEl ->
            when (rowEl) {
                is JsonArray -> {
                    if (rowEl.size > columnNames.size) return@mapNotNull null
                    val cells = rowEl.map { cell -> cell.toLegacyCellText() }.toMutableList()
                    while (cells.size < columnNames.size) cells += ""
                    cells
                }
                is JsonObject -> {
                    val lowerMap = rowEl.entries.associate { (k, v) -> k.lowercase() to v }
                    columnNames.map { colName ->
                        val v = lowerMap[colName.lowercase()]
                        v?.toLegacyCellText().orEmpty()
                    }
                }
                else -> null
            }
        }

        val (highlightRow, highlightCol) = parseTableHighlight(obj["highlight"], columnNames, rows)
        return GenUiBlock.LegacyTable(
            caption = caption,
            columns = columnNames,
            rows = rows,
            highlightRow = highlightRow,
            highlightColumn = highlightCol,
            stateKey = "legacy_table:$path:${caption.orEmpty()}",
            path = path,
            align = align,
            textAlign = textAlign,
        )
    }

    private fun parseTableHighlight(
        highlightEl: JsonElement?,
        columns: List<String>,
        rows: List<List<String>>,
    ): Pair<Int?, Int?> {
        when (highlightEl) {
            null, is JsonNull -> return null to null
            is JsonPrimitive -> {
                val asInt = highlightEl.intOrNull
                if (asInt != null && asInt in rows.indices) return asInt to null
                val wanted = highlightEl.contentOrNull?.trim()?.lowercase() ?: return null to null
                val rowMatch = rows.indexOfFirst { it.firstOrNull()?.lowercase() == wanted }
                if (rowMatch >= 0) return rowMatch to null
                val colMatch = columns.indexOfFirst { it.lowercase() == wanted }
                if (colMatch >= 0) return null to colMatch
            }
            is JsonObject -> {
                val r = highlightEl.int("row")?.takeIf { it in rows.indices }
                if (r != null) return r to null
                val c = (highlightEl.int("column") ?: highlightEl.int("col"))?.takeIf { it in columns.indices }
                if (c != null) return null to c
            }
            else -> Unit
        }
        return null to null
    }

    private fun parseChart(
        obj: JsonObject,
        path: String,
        align: GenUiAlign?,
        textAlign: GenUiAlign?,
        diagnostics: MutableList<String>,
    ): GenUiBlock? {
        val kind = ChartKind.fromRaw(obj.rawStr("kind"))
        val title = obj.str("title", maxLength = 80)
        val unit = obj.str("unit", maxLength = 20)
        val caveat = obj.str("caveat", maxLength = 160)
        val stepped = obj.bool("stepped") == true && (kind == ChartKind.LINE || kind == ChartKind.COMBO)
        val sortDesc = obj.bool("sortDesc") == true && (kind == ChartKind.BAR || kind == ChartKind.HBAR)
        val toneChange = obj.rawStr("tone")?.trim() == "change" && kind == ChartKind.LINE

        var xLabels = obj.array("x")
            ?.take(MAX_CHART_POINTS)
            ?.map { el ->
                (el as? JsonPrimitive)?.asCellString(40).orEmpty()
            }
            .orEmpty()

        val rawSeriesList = obj.array("series")?.mapNotNull { it as? JsonObject }.orEmpty()
        val topPoints = obj.array("points")?.mapNotNull { it as? JsonObject }

        when (kind) {
            ChartKind.SCATTER -> {
                val sourceSeries = if (rawSeriesList.isEmpty() && topPoints != null) {
                    listOf(JsonObject(emptyMap()) to topPoints)
                } else {
                    rawSeriesList.take(2).mapIndexed { idx, sObj ->
                        val pts = sObj.array("points")?.mapNotNull { it as? JsonObject }
                            ?: if (idx == 0) topPoints else null
                        sObj to pts.orEmpty()
                    }
                }
                val parsedSeries = sourceSeries.mapNotNull { (sObj, pts) ->
                    val points = pts.take(200).mapNotNull { p ->
                        val px = p.finiteDouble("x") ?: return@mapNotNull null
                        val py = if (p["y"] is JsonNull || p["y"] == null) null else p.finiteDouble("y")
                        ScatterPointSpec(x = px, y = py, label = p.str("label", maxLength = 40))
                    }
                    if (points.none { it.y != null }) null else ChartSeriesSpec(
                        name = sObj.str("name", maxLength = 40) ?: "Series",
                        scatterPoints = points,
                    )
                }
                if (parsedSeries.isEmpty()) return drop(diagnostics, path, "scatter chart needs valid points")
                return GenUiBlock.Chart(
                    title = title,
                    kind = kind,
                    unit = unit,
                    series = parsedSeries,
                    caveat = caveat,
                    path = path,
                    align = align,
                    textAlign = textAlign,
                )
            }

            ChartKind.WATERFALL -> {
                val firstSeries = rawSeriesList.firstOrNull()
                val pts = firstSeries?.array("points")?.mapNotNull { it as? JsonObject }
                    ?: topPoints
                    ?: return drop(diagnostics, path, "waterfall chart needs points")
                val parsedPoints = pts.take(30).mapIndexed { idx, p ->
                    WaterfallPointSpec(
                        label = p.str("label", maxLength = 40) ?: "Step ${idx + 1}",
                        value = p.finiteDouble("value"),
                        isTotal = p.bool("total") == true,
                    )
                }
                if (parsedPoints.none { it.value != null || it.isTotal }) {
                    return drop(diagnostics, path, "waterfall needs at least one value or total")
                }
                return GenUiBlock.Chart(
                    title = title,
                    kind = kind,
                    unit = unit,
                    xLabels = parsedPoints.map { it.label },
                    series = listOf(
                        ChartSeriesSpec(
                            name = firstSeries?.str("name", maxLength = 40) ?: (title ?: "Bridge"),
                            waterfallPoints = parsedPoints,
                        ),
                    ),
                    caveat = caveat,
                    path = path,
                    align = align,
                    textAlign = textAlign,
                )
            }

            ChartKind.RANGE -> {
                val firstSeries = rawSeriesList.firstOrNull()
                val hasArrays = firstSeries != null && (firstSeries["low"] is JsonArray || firstSeries["high"] is JsonArray)
                val rangePoints = if (!hasArrays) {
                    firstSeries?.array("points")?.take(MAX_CHART_POINTS)?.mapNotNull { it as? JsonObject }
                        ?: topPoints?.take(MAX_CHART_POINTS)
                } else {
                    null
                }
                val lows: List<Double?>
                val highs: List<Double?>
                val nows: List<Double?>
                if (rangePoints != null) {
                    if (xLabels.isEmpty()) {
                        xLabels = rangePoints.mapIndexed { idx, p ->
                            p.firstText("label", "x", maxLength = 40) ?: "Point ${idx + 1}"
                        }
                    }
                    lows = rangePoints.map { it.finiteDouble("low") }
                    highs = rangePoints.map { it.finiteDouble("high") }
                    nows = rangePoints.map { it.finiteDouble("now") }
                } else if (firstSeries != null) {
                    lows = firstSeries.doubleOrNullList("low")
                    highs = firstSeries.doubleOrNullList("high")
                    nows = firstSeries.doubleOrNullList("now")
                } else {
                    return drop(diagnostics, path, "range chart needs low/high data")
                }
                if (xLabels.isEmpty() || lows.isEmpty() || highs.isEmpty()) {
                    return drop(diagnostics, path, "range chart missing x or bounds")
                }
                return GenUiBlock.Chart(
                    title = title,
                    kind = kind,
                    unit = unit,
                    xLabels = xLabels,
                    series = listOf(
                        ChartSeriesSpec(
                            name = firstSeries?.str("name", maxLength = 40) ?: (title ?: "Range"),
                            low = lows,
                            high = highs,
                            now = nows,
                        ),
                    ),
                    caveat = caveat,
                    path = path,
                    align = align,
                    textAlign = textAlign,
                )
            }

            else -> {
                if (xLabels.isEmpty() || rawSeriesList.isEmpty()) {
                    return drop(diagnostics, path, "chart needs x labels and series")
                }
                val maxSeries = when (kind) {
                    ChartKind.HISTOGRAM -> 1
                    ChartKind.STACKED, ChartKind.AREA -> 6
                    else -> 3
                }
                var parsedSeries = rawSeriesList.take(maxSeries).mapIndexedNotNull { idx, sObj ->
                    val vals = sObj.doubleOrNullList("data")
                    if (vals.isEmpty()) return@mapIndexedNotNull null
                    val padded = MutableList(xLabels.size) { i -> vals.getOrNull(i) }
                    ChartSeriesSpec(
                        name = sObj.str("name", maxLength = 40) ?: "Series ${idx + 1}",
                        data = padded,
                        asLineInCombo = kind == ChartKind.COMBO && (idx > 0 || sObj.rawStr("kind") == "line"),
                    )
                }
                if (parsedSeries.isEmpty() || parsedSeries.all { s -> s.data.all { it == null } }) {
                    return drop(diagnostics, path, "chart series contain no finite values")
                }
                if (sortDesc) {
                    val primaryData = parsedSeries.first().data
                    val sortedOrder = xLabels.indices.sortedWith(
                        compareBy<Int> { primaryData.getOrNull(it) == null }
                            .thenByDescending { primaryData.getOrNull(it) ?: Double.NEGATIVE_INFINITY },
                    )
                    xLabels = sortedOrder.map { xLabels[it] }
                    parsedSeries = parsedSeries.map { s ->
                        s.copy(data = sortedOrder.map { s.data.getOrNull(it) })
                    }
                }
                return GenUiBlock.Chart(
                    title = title,
                    kind = kind,
                    unit = unit,
                    xLabels = xLabels,
                    series = parsedSeries,
                    stepped = stepped,
                    sortDesc = sortDesc,
                    toneChange = toneChange,
                    caveat = caveat,
                    path = path,
                    align = align,
                    textAlign = textAlign,
                )
            }
        }
    }

    private fun parseHeatmap(
        obj: JsonObject,
        path: String,
        align: GenUiAlign?,
        textAlign: GenUiAlign?,
        diagnostics: MutableList<String>,
    ): GenUiBlock? {
        val rowLabels = obj.array("rows")?.take(16)?.map { (it as? JsonPrimitive)?.asCellString(40).orEmpty() }.orEmpty()
        val colLabels = obj.array("cols")?.take(16)?.map { (it as? JsonPrimitive)?.asCellString(40).orEmpty() }.orEmpty()
        val rawValues = obj.array("values")
        if (rowLabels.isEmpty() || colLabels.isEmpty() || rawValues == null) {
            return drop(diagnostics, path, "heatmap needs rows, cols, and values")
        }
        val grid = rowLabels.indices.map { rIdx ->
            val rowArr = rawValues.getOrNull(rIdx) as? JsonArray
            colLabels.indices.map { cIdx ->
                (rowArr?.getOrNull(cIdx) as? JsonPrimitive)?.doubleOrNull?.takeIf { it.isFinite() }
            }
        }
        if (grid.all { r -> r.all { it == null } }) {
            return drop(diagnostics, path, "heatmap has no numeric cells")
        }
        return GenUiBlock.Heatmap(
            title = obj.str("title", maxLength = 80),
            unit = obj.str("unit", maxLength = 20),
            rowLabels = rowLabels,
            colLabels = colLabels,
            values = grid,
            path = path,
            align = align,
            textAlign = textAlign,
        )
    }

    private fun parseProgress(
        obj: JsonObject,
        path: String,
        align: GenUiAlign?,
        textAlign: GenUiAlign?,
        diagnostics: MutableList<String>,
    ): GenUiBlock? {
        val title = obj.firstText("title", "label", maxLength = 120)
            ?: return drop(diagnostics, path, "progress needs title")
        if (!obj.containsKey("value") || !obj.containsKey("goal")) {
            return drop(diagnostics, path, "progress needs value and goal")
        }
        val value = if (obj["value"] is JsonNull) null else obj.finiteDouble("value")
        val goal = if (obj["goal"] is JsonNull) null else obj.finiteDouble("goal")?.takeIf { it > 0.0 }
        val thresholds = obj.array("thresholds")
            .orEmpty()
            .mapNotNull { el ->
                val m = el as? JsonObject ?: return@mapNotNull null
                val at = m.finiteDouble("at") ?: return@mapNotNull null
                val label = m.str("label", maxLength = 28)
                    ?: m.finiteDouble("label")?.let(GenUiNumberFormatter::formatNumber)
                val tone = m.rawStr("tone")?.let { GenUiTone.fromRaw(it) }
                ProgressThresholdSpec(at = at, label = label, tone = tone)
            }
            .sortedBy { it.at }
            .take(6)

        val segments = obj.array("segments")
            .orEmpty()
            .mapNotNull { el ->
                val s = el as? JsonObject ?: return@mapNotNull null
                val segVal = s.finiteDouble("value")?.takeIf { it >= 0.0 } ?: return@mapNotNull null
                ProgressSegmentSpec(
                    value = segVal,
                    label = s.str("label", maxLength = 28),
                    tone = GenUiTone.fromRaw(s.rawStr("tone"), defaultTone = GenUiTone.GOOD),
                )
            }
            .take(5)

        val resolvedTone = computeProgressZoneTone(
            value = value,
            goal = goal,
            explicitTone = obj.rawStr("tone")?.let { GenUiTone.fromRaw(it, defaultTone = GenUiTone.GOOD) } ?: GenUiTone.GOOD,
            thresholds = thresholds,
        )
        return GenUiBlock.Progress(
            title = title,
            value = value,
            goal = goal,
            unit = obj.str("unit", maxLength = 20),
            shape = ProgressShape.fromRaw(obj.rawStr("shape")),
            tone = resolvedTone,
            showPercent = obj.bool("show_percent") == true,
            thresholds = thresholds,
            segments = segments,
            path = path,
            align = align,
            textAlign = textAlign,
        )
    }

    private fun computeProgressZoneTone(
        value: Double?,
        goal: Double?,
        explicitTone: GenUiTone,
        thresholds: List<ProgressThresholdSpec>,
    ): GenUiTone {
        if (value == null || goal == null) return explicitTone
        val bands = mutableListOf<Triple<Double, Double, GenUiTone>>()
        var start = 0.0
        for (mark in thresholds) {
            val markTone = mark.tone ?: continue
            val end = maxOf(start, minOf(mark.at, goal))
            if (end > start) {
                bands += Triple(start, end, markTone)
            }
            start = end
        }
        if (bands.isEmpty()) return explicitTone
        return bands.firstOrNull { (_, to, _) -> value <= to }?.third ?: bands.last().third
    }

    private fun parseStreak(
        obj: JsonObject,
        path: String,
        align: GenUiAlign?,
        textAlign: GenUiAlign?,
        diagnostics: MutableList<String>,
    ): GenUiBlock? {
        val count = obj.finiteDouble("count")?.toInt()
            ?: return drop(diagnostics, path, "streak needs count")
        val label = obj.firstText("label", "title", maxLength = 80) ?: "Current streak"
        val unit = obj.str("unit", maxLength = 20) ?: "days"
        val week = obj.array("week")
            ?.take(7)
            ?.mapIndexedNotNull { idx, el ->
                when (el) {
                    is JsonPrimitive -> {
                        val b = el.booleanOrNull ?: return@mapIndexedNotNull null
                        StreakDaySpec(label = DEFAULT_WEEK_INITIALS[idx % 7], done = b)
                    }
                    is JsonObject -> {
                        val lbl = el.firstText("label", "day", maxLength = 8) ?: DEFAULT_WEEK_INITIALS[idx % 7]
                        val done = el.bool("done") ?: el.bool("hit") ?: ((el.finiteDouble("value") ?: 0.0) > 0.0)
                        StreakDaySpec(label = lbl, done = done)
                    }
                    else -> null
                }
            }
            .orEmpty()
        return GenUiBlock.Streak(
            label = label,
            count = count,
            unit = unit,
            week = week,
            path = path,
            align = align,
            textAlign = textAlign,
        )
    }

    private fun parseTimeline(
        obj: JsonObject,
        path: String,
        align: GenUiAlign?,
        textAlign: GenUiAlign?,
        diagnostics: MutableList<String>,
    ): GenUiBlock? {
        val rawGroups = obj.array("groups")
        val groups = if (rawGroups != null) {
            rawGroups.take(14).mapNotNull { gEl ->
                val gObj = gEl as? JsonObject ?: return@mapNotNull null
                val stops = parseTimelineStops(gObj.firstArray("items", "events", "stops", "steps"))
                if (stops.isEmpty()) null else TimelineGroupSpec(
                    label = gObj.firstText("label", "title", maxLength = 80),
                    items = stops,
                )
            }
        } else {
            val flatStops = parseTimelineStops(obj.firstArray("items", "events", "stops", "steps"))
            if (flatStops.isEmpty()) emptyList() else listOf(TimelineGroupSpec(label = null, items = flatStops))
        }
        if (groups.isEmpty()) return drop(diagnostics, path, "timeline has no stops")
        return GenUiBlock.Timeline(
            title = obj.str("title", maxLength = 120),
            groups = groups,
            path = path,
            align = align,
            textAlign = textAlign,
        )
    }

    private fun parseTimelineStops(arr: JsonArray?): List<TimelineStopSpec> =
        arr.orEmpty().take(12).mapNotNull { el ->
            val itemObj = el as? JsonObject ?: return@mapNotNull null
            val title = itemObj.firstText("title", "label", "name", maxLength = 120) ?: return@mapNotNull null
            TimelineStopSpec(
                title = title,
                time = itemObj.str("time", maxLength = 40),
                place = itemObj.str("place", maxLength = 80),
                note = itemObj.firstText("note", "text", "subtitle", maxLength = 200),
            )
        }

    private fun parseCalendar(
        obj: JsonObject,
        path: String,
        align: GenUiAlign?,
        textAlign: GenUiAlign?,
        diagnostics: MutableList<String>,
    ): GenUiBlock? {
        val dateStr = obj.isoDatePrefix("date") ?: return drop(diagnostics, path, "calendar needs date")
        val parsedDate = parseIsoLocalDate(dateStr) ?: return drop(diagnostics, path, "calendar invalid YYYY-MM-DD")
        val events = obj.array("events")
            .orEmpty()
            .take(12)
            .mapNotNull { el ->
                val ev = el as? JsonObject ?: return@mapNotNull null
                val title = ev.str("title", maxLength = 120) ?: return@mapNotNull null
                val start = formatHourMinute(ev.str("start", maxLength = 40)) ?: return@mapNotNull null
                CalendarEventSpec(
                    title = title,
                    start = start,
                    end = formatHourMinute(ev.str("end", maxLength = 40)),
                    place = ev.str("place", maxLength = 80),
                )
            }
        val week = obj.array("week")
            .orEmpty()
            .take(7)
            .mapNotNull { el ->
                val dayObj = el as? JsonObject ?: return@mapNotNull null
                val dayIso = dayObj.isoDatePrefix("date") ?: return@mapNotNull null
                val d = parseIsoLocalDate(dayIso) ?: return@mapNotNull null
                val hasEvents = dayObj.bool("busy") ?: dayObj.bool("events")
                    ?: ((dayObj.int("count") ?: 0) > 0)
                CalendarWeekDaySpec(
                    dateIso = dayIso,
                    dayShort = d.format(DAY_SHORT_FMT),
                    dayNumber = d.dayOfMonth.toString(),
                    hasEvents = hasEvents || (dayIso == dateStr && events.isNotEmpty()),
                    isSelected = dayIso == dateStr,
                )
            }
        val safeAsk = GenUiSafetyFilter.sanitizePromptToRun(obj.rawStr("ask"))
        return GenUiBlock.Calendar(
            dateIso = dateStr,
            formattedDate = parsedDate.format(DATE_DISPLAY_FMT),
            events = events,
            week = week,
            ask = safeAsk,
            path = path,
            align = align,
            textAlign = textAlign,
        )
    }

    private fun parseUpNext(
        obj: JsonObject,
        path: String,
        align: GenUiAlign?,
        textAlign: GenUiAlign?,
        diagnostics: MutableList<String>,
    ): GenUiBlock? {
        val items = obj.array("items")
            .orEmpty()
            .take(12)
            .mapNotNull { el ->
                val itObj = el as? JsonObject ?: return@mapNotNull null
                val iso = itObj.isoDatePrefix("date") ?: return@mapNotNull null
                val date = parseIsoLocalDate(iso) ?: return@mapNotNull null
                val title = itObj.str("title", maxLength = 120) ?: return@mapNotNull null
                val rawAsk = itObj.rawStr("ask")
                if (rawAsk != null && GenUiSafetyFilter.actsBeforeTheModel(rawAsk)) {
                    return@mapNotNull null
                }
                UpNextItemSpec(
                    dateIso = iso,
                    dateLabel = date.format(DATE_DISPLAY_FMT),
                    title = title,
                    kind = itObj.str("kind", maxLength = 24),
                    timeOrAmount = itObj.str("time", maxLength = 40) ?: itObj.str("amount", maxLength = 40),
                    state = itObj.str("state", maxLength = 16)?.takeIf { it in setOf("overdue", "today", "soon") },
                    stateText = itObj.str("stateText", maxLength = 40),
                    ask = GenUiSafetyFilter.sanitizePromptToRun(rawAsk),
                )
            }
        if (items.isEmpty()) return drop(diagnostics, path, "upnext has no items")
        return GenUiBlock.UpNext(
            title = obj.str("title", maxLength = 80) ?: "Up next",
            items = items,
            path = path,
            align = align,
            textAlign = textAlign,
        )
    }

    private fun parseWeather(
        obj: JsonObject,
        path: String,
        align: GenUiAlign?,
        textAlign: GenUiAlign?,
        diagnostics: MutableList<String>,
    ): GenUiBlock? {
        val temp = obj.finiteDouble("temp") ?: return drop(diagnostics, path, "weather needs numeric temp")
        val place = obj.str("place", maxLength = 80) ?: return drop(diagnostics, path, "weather needs place")
        return GenUiBlock.Weather(
            place = place,
            temp = temp,
            condition = obj.str("condition", maxLength = 60),
            high = obj.finiteDouble("high"),
            low = obj.finiteDouble("low"),
            unit = obj.str("unit", maxLength = 8),
            path = path,
            align = align,
            textAlign = textAlign,
        )
    }

    private fun parseFlow(
        obj: JsonObject,
        path: String,
        align: GenUiAlign?,
        textAlign: GenUiAlign?,
        diagnostics: MutableList<String>,
    ): GenUiBlock? {
        val rawNodes = obj.array("nodes") ?: return drop(diagnostics, path, "flow needs nodes")
        val seenIds = mutableSetOf<String>()
        val nodes = rawNodes.take(10).mapIndexedNotNull { idx, el ->
            val nObj = el as? JsonObject ?: return@mapIndexedNotNull null
            val id = nObj.slug("id") ?: "n$idx"
            if (!seenIds.add(id)) return@mapIndexedNotNull null
            val label = nObj.str("label", maxLength = 40) ?: return@mapIndexedNotNull null
            FlowNodeSpec(
                id = id,
                label = label,
                note = nObj.str("note", maxLength = 280),
                icon = nObj.str("icon", maxLength = 32),
                holds = parseFlowChips(nObj["holds"]),
            )
        }
        if (nodes.size < 2) return drop(diagnostics, path, "flow needs >= 2 nodes")
        val groups = obj.array("groups")
            .orEmpty()
            .take(3)
            .mapNotNull { el ->
                val gObj = el as? JsonObject ?: return@mapNotNull null
                val label = gObj.str("label", maxLength = 40) ?: return@mapNotNull null
                val ids = gObj.array("nodes")
                    ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim() }
                    ?.filter { id -> nodes.any { it.id == id } }
                    .orEmpty()
                if (ids.isEmpty()) null else FlowGroupSpec(
                    label = label,
                    nodeIds = ids,
                    repeatCount = gObj.int("count")?.takeIf { it in 2..100 },
                )
            }
        val flowId = obj.slug("id")
        return GenUiBlock.Flow(
            id = flowId,
            title = obj.str("title", maxLength = 80),
            direction = if (obj.rawStr("direction") == "down") FlowDirection.DOWN else FlowDirection.RIGHT,
            nodes = nodes,
            groups = groups,
            stateKey = "flow:${flowId ?: path}",
            path = path,
            align = align,
            textAlign = textAlign,
        )
    }

    private fun parseFlowChips(raw: JsonElement?): List<FlowChipSpec> =
        (raw as? JsonArray).orEmpty().take(10).mapNotNull { chipEl ->
            when (chipEl) {
                is JsonPrimitive -> {
                    val txt = GenUiSafetyFilter.cleanDisplayText(chipEl.contentOrNull, maxLength = 16)
                    if (txt.isEmpty()) null else FlowChipSpec(text = txt)
                }
                is JsonObject -> {
                    val txt = chipEl.str("text", maxLength = 16) ?: return@mapNotNull null
                    FlowChipSpec(text = txt, isAccent = chipEl.rawStr("tone") == "accent")
                }
                else -> null
            }
        }

    private fun parseSteps(
        obj: JsonObject,
        path: String,
        align: GenUiAlign?,
        textAlign: GenUiAlign?,
        diagnostics: MutableList<String>,
    ): GenUiBlock? {
        val rawItems = obj.array("items") ?: return drop(diagnostics, path, "steps needs items")
        val items = rawItems.take(12).mapNotNull { el ->
            val sObj = el as? JsonObject ?: return@mapNotNull null
            val title = sObj.str("title", maxLength = 80) ?: return@mapNotNull null
            val holdsMap = (sObj["holds"] as? JsonObject)
                ?.entries
                ?.take(10)
                ?.mapNotNull { (nodeId, chipsEl) ->
                    val slug = nodeId.takeIf { SLUG_REGEX.matches(it) } ?: return@mapNotNull null
                    slug to parseFlowChips(chipsEl)
                }
                ?.toMap()
                .orEmpty()
            StepWalkthroughItemSpec(
                title = title,
                text = sObj.str("text", maxLength = 600, singleLine = false),
                targetNodeId = sObj.slug("node"),
                imageUrl = GenUiSafetyFilter.sanitizeHttpUrl(sObj.rawStr("image")),
                holdsOverrides = holdsMap,
                sendPacket = sObj.bool("send") == true,
                tickCount = sObj.int("tick")?.takeIf { it in 1..20 },
            )
        }
        if (items.size < 2) return drop(diagnostics, path, "steps needs >= 2 items")
        val targetFlowId = obj.slug("for")
        return GenUiBlock.Steps(
            title = obj.str("title", maxLength = 80),
            targetFlowId = targetFlowId,
            items = items,
            stateKey = "steps:${targetFlowId ?: path}",
            path = path,
            align = align,
            textAlign = textAlign,
        )
    }

    private fun parseLayers(
        obj: JsonObject,
        path: String,
        align: GenUiAlign?,
        textAlign: GenUiAlign?,
        diagnostics: MutableList<String>,
    ): GenUiBlock? {
        val rawLayers = obj.array("layers") ?: return drop(diagnostics, path, "layers needs layers array")
        val slabs = rawLayers.take(12).mapIndexedNotNull { idx, el ->
            val lObj = el as? JsonObject ?: return@mapIndexedNotNull null
            val id = lObj.slug("id") ?: "l$idx"
            val label = lObj.str("label", maxLength = 32) ?: return@mapIndexedNotNull null
            LayerSlabSpec(
                id = id,
                label = label,
                tone = lObj.str("tone", maxLength = 16) ?: "accent",
                note = lObj.str("note", maxLength = 280),
            )
        }
        if (slabs.size < 2) return drop(diagnostics, path, "layers needs >= 2 slabs")
        return GenUiBlock.Layers(
            id = obj.slug("id"),
            title = obj.str("title", maxLength = 80),
            caption = obj.str("caption", maxLength = 200),
            layers = slabs,
            stateKey = "layers:$path",
            path = path,
            align = align,
            textAlign = textAlign,
        )
    }

    private fun parseFlip(
        obj: JsonObject,
        path: String,
        align: GenUiAlign?,
        textAlign: GenUiAlign?,
        diagnostics: MutableList<String>,
    ): GenUiBlock? {
        val cards = obj.array("cards")
            .orEmpty()
            .take(12)
            .mapNotNull { el ->
                val cObj = el as? JsonObject ?: return@mapNotNull null
                val front = cObj.firstText("front", "question", maxLength = 140) ?: return@mapNotNull null
                val back = cObj.firstText("back", "answer", maxLength = 260) ?: return@mapNotNull null
                FlipCardSpec(front = front, back = back)
            }
        if (cards.isEmpty()) return drop(diagnostics, path, "flip needs >= 1 card")
        return GenUiBlock.Flip(
            title = obj.str("title", maxLength = 80),
            cards = cards,
            stateKey = "flip:$path",
            path = path,
            align = align,
            textAlign = textAlign,
        )
    }

    private fun parseImages(
        obj: JsonObject,
        path: String,
        align: GenUiAlign?,
        textAlign: GenUiAlign?,
        diagnostics: MutableList<String>,
    ): GenUiBlock? {
        val rawPhotos = obj.firstArray("images", "photos", "items")
            ?: return drop(diagnostics, path, "images needs images array")
        val slides = rawPhotos.take(12).mapNotNull { el ->
            val pObj = el as? JsonObject ?: return@mapNotNull null
            val rawUrl = pObj.rawStr("url") ?: pObj.rawStr("src") ?: pObj.rawStr("image")
            val safeUrl = GenUiSafetyFilter.sanitizeHttpUrl(rawUrl)
            if (safeUrl == null) {
                diagnostics += "$path: rejected unsafe image URL."
                return@mapNotNull null
            }
            ImageSlideSpec(
                url = safeUrl,
                caption = pObj.firstText("caption", "title", maxLength = 160),
                alt = pObj.firstText("alt", "caption", maxLength = 160),
                source = pObj.str("source", maxLength = 80),
            )
        }
        if (slides.isEmpty()) return drop(diagnostics, path, "images has no safe http(s) URLs")
        return GenUiBlock.Images(
            title = obj.str("title", maxLength = 80),
            images = slides,
            path = path,
            align = align,
            textAlign = textAlign,
        )
    }

    private fun parseChecklist(
        obj: JsonObject,
        path: String,
        align: GenUiAlign?,
        textAlign: GenUiAlign?,
        diagnostics: MutableList<String>,
        checklistOccurrences: MutableMap<String, Int>,
    ): GenUiBlock? {
        val collected = mutableListOf<Pair<ChecklistItemSpec, Boolean>>()

        fun collectOne(itemEl: JsonElement, groupLabel: String?) {
            if (collected.size >= 40) return
            when (itemEl) {
                is JsonPrimitive -> {
                    val txt = GenUiSafetyFilter.cleanDisplayText(itemEl.contentOrNull, maxLength = 160)
                    if (txt.isNotEmpty()) {
                        collected += ChecklistItemSpec(text = txt, group = groupLabel) to false
                    }
                }
                is JsonObject -> {
                    val txt = itemEl.firstText("text", "title", "label", "name", maxLength = 160) ?: return
                    val grp = itemEl.firstText("group", "section", "category", maxLength = 60) ?: groupLabel
                    val rawState = itemEl.rawStr("state")?.trim()?.lowercase()
                    val foldedState = when (rawState) {
                        "pending", "todo", "to do" -> "pending"
                        "active", "in progress", "doing" -> "active"
                        "done", "complete", "completed" -> "done"
                        "blocked" -> "blocked"
                        "skipped" -> "skipped"
                        else -> null
                    }
                    val isDone = itemEl.bool("done") == true || itemEl.bool("checked") == true || foldedState == "done"
                    val enumState = when (foldedState) {
                        "pending" -> ChecklistItemState.PENDING
                        "active" -> ChecklistItemState.ACTIVE
                        "blocked" -> ChecklistItemState.BLOCKED
                        "skipped" -> ChecklistItemState.SKIPPED
                        else -> null
                    }
                    val sourceIds = itemEl.firstArray("sourceIds", "sources")
                        .orEmpty()
                        .take(4)
                        .mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.let { s -> GenUiSafetyFilter.cleanDisplayText(s, 40) }?.ifEmpty { null } }
                    collected += ChecklistItemSpec(
                        text = txt,
                        group = grp,
                        id = itemEl.str("id", maxLength = 40),
                        state = if (isDone) null else enumState,
                        owner = itemEl.str("owner", maxLength = 40),
                        note = itemEl.str("note", maxLength = 120),
                        sourceIds = sourceIds,
                    ) to isDone
                }
                else -> Unit
            }
        }

        obj.firstArray("items", "tasks", "steps")?.forEach { collectOne(it, groupLabel = null) }
        obj.firstArray("groups", "sections")?.forEach { grpEl ->
            val gObj = grpEl as? JsonObject ?: return@forEach
            val gLabel = gObj.firstText("label", "title", "name", maxLength = 60)
            gObj.firstArray("items", "tasks")?.forEach { collectOne(it, groupLabel = gLabel) }
        }

        if (collected.isEmpty()) return drop(diagnostics, path, "checklist has no items")
        val items = collected.map { it.first }
        val initialTicks = collected.mapIndexedNotNull { idx, pair -> idx.takeIf { pair.second } }.toSet()
        val title = obj.firstText("title", "label", maxLength = 80)
        val compact = obj.rawStr("density")?.trim()?.equals("compact", ignoreCase = true) == true
        val identityHash = computeChecklistIdentityKey(title, items)
        val occurrence = checklistOccurrences[identityHash] ?: 0
        checklistOccurrences[identityHash] = occurrence + 1
        return GenUiBlock.Checklist(
            title = title,
            numbered = obj.bool("numbered") == true || obj.bool("ordered") == true,
            compact = compact,
            items = items,
            initialTicks = initialTicks,
            stateKey = path,
            identityStateKey = "k:$identityHash:$occurrence",
            path = path,
            align = align,
            textAlign = textAlign,
        )
    }

    private fun computeChecklistIdentityKey(title: String?, items: List<ChecklistItemSpec>): String {
        val canonical = buildString {
            append("checklist|")
            append(title.orEmpty())
            for (item in items) {
                append('|').append(item.id ?: item.text)
            }
        }
        var hash = 0x811c9dc5u
        for (ch in canonical) {
            hash = hash xor ch.code.toUInt()
            hash *= 0x01000193u
        }
        return hash.toString(16)
    }

    private fun parseActions(
        obj: JsonObject,
        path: String,
        align: GenUiAlign?,
        textAlign: GenUiAlign?,
        diagnostics: MutableList<String>,
    ): GenUiBlock? {
        val items = obj.firstArray("items", "buttons")
            .orEmpty()
            .take(4)
            .mapNotNull { el ->
                val bObj = el as? JsonObject ?: return@mapNotNull null
                val label = bObj.firstText("label", "text", maxLength = 120) ?: return@mapNotNull null
                val rawRun = bObj.rawStr("run") ?: bObj.rawStr("ask") ?: bObj.rawStr("message")
                val safeRun = GenUiSafetyFilter.sanitizePromptToRun(rawRun)
                if (safeRun == null) {
                    diagnostics += "$path: rejected unsafe action button '$label'."
                    null
                } else {
                    ActionButtonSpec(label = label, run = safeRun)
                }
            }
        if (items.isEmpty()) return drop(diagnostics, path, "actions has no safe buttons")
        return GenUiBlock.Actions(items = items, path = path, align = align, textAlign = textAlign)
    }

    private fun parseTiles(
        obj: JsonObject,
        path: String,
        align: GenUiAlign?,
        textAlign: GenUiAlign?,
        diagnostics: MutableList<String>,
    ): GenUiBlock? {
        val items = obj.array("items")
            .orEmpty()
            .take(8)
            .mapNotNull { el ->
                val tObj = el as? JsonObject ?: return@mapNotNull null
                val title = tObj.firstText("title", "label", "name", maxLength = 120) ?: return@mapNotNull null
                val rawRun = tObj.rawStr("run")
                val rawAsk = tObj.rawStr("ask")
                if (
                    (rawRun != null && GenUiSafetyFilter.actsBeforeTheModel(rawRun)) ||
                    (rawAsk != null && GenUiSafetyFilter.actsBeforeTheModel(rawAsk))
                ) {
                    diagnostics += "$path: rejected unsafe tile '$title'."
                    return@mapNotNull null
                }
                val explicitImage = GenUiSafetyFilter.sanitizeHttpUrl(tObj.rawStr("image") ?: tObj.rawStr("src"))
                val clickUrl = GenUiSafetyFilter.sanitizeHttpUrl(tObj.rawStr("href") ?: tObj.rawStr("url"))
                TileCardSpec(
                    title = title,
                    subtitle = tObj.str("subtitle", maxLength = 160),
                    badge = tObj.str("badge", maxLength = 32),
                    imageUrl = explicitImage,
                    run = GenUiSafetyFilter.sanitizePromptToRun(rawRun),
                    ask = GenUiSafetyFilter.sanitizePromptToRun(rawAsk),
                    url = clickUrl,
                )
            }
        if (items.isEmpty()) return drop(diagnostics, path, "tiles has no valid items")
        return GenUiBlock.Tiles(
            title = obj.str("title", maxLength = 80),
            items = items,
            path = path,
            align = align,
            textAlign = textAlign,
        )
    }

    private fun parseForm(
        obj: JsonObject,
        path: String,
        align: GenUiAlign?,
        textAlign: GenUiAlign?,
        diagnostics: MutableList<String>,
    ): GenUiBlock? {
        val rawFields = obj.array("fields") ?: return drop(diagnostics, path, "form needs fields")
        val seenIds = mutableSetOf<String>()
        val reserved = setOf("__proto__", "constructor", "prototype")
        val fields = rawFields.take(12).mapNotNull { el ->
            val fObj = el as? JsonObject ?: return@mapNotNull null
            val kind = FormFieldKind.fromRaw(fObj.rawStr("kind")) ?: return@mapNotNull null
            val id = fObj.str("id", maxLength = 40)
                ?.takeIf { it !in reserved && Regex("^[A-Za-z_][\\w-]{0,39}$").matches(it) }
                ?: return@mapNotNull null
            if (!seenIds.add(id)) return@mapNotNull null
            val label = fObj.firstText("label", "title", maxLength = 80) ?: id
            val options = fObj.array("options")
                .orEmpty()
                .take(16)
                .mapNotNull { optEl ->
                    when (optEl) {
                        is JsonPrimitive -> {
                            val v = GenUiSafetyFilter.cleanDisplayText(optEl.contentOrNull, 60)
                            if (v.isEmpty()) null else FormOptionSpec(value = v, label = v)
                        }
                        is JsonObject -> {
                            val v = optEl.firstText("value", "label", maxLength = 60) ?: return@mapNotNull null
                            val l = optEl.firstText("label", "value", maxLength = 60) ?: v
                            FormOptionSpec(value = v, label = l, note = optEl.str("note", maxLength = 80))
                        }
                        else -> null
                    }
                }
            if ((kind == FormFieldKind.SELECT || kind == FormFieldKind.RADIO || kind == FormFieldKind.CHECKBOX) && options.isEmpty()) {
                return@mapNotNull null
            }
            var min = (fObj.finiteDouble("min") ?: 0.0).coerceIn(-SLIDER_BOUND_ABS, SLIDER_BOUND_ABS)
            val maxLimit = (min + SLIDER_MAX_SPAN).coerceAtMost(SLIDER_BOUND_ABS)
            val rawMax = fObj.finiteDouble("max")?.coerceIn(-SLIDER_BOUND_ABS, maxLimit)
            val max = if (rawMax != null && rawMax > min) {
                rawMax
            } else if (min < maxLimit) {
                (min + 100.0).coerceAtMost(maxLimit)
            } else {
                min = SLIDER_BOUND_ABS - 100.0
                SLIDER_BOUND_ABS
            }
            val span = (max - min).coerceAtLeast(1e-9)
            val step = (fObj.finiteDouble("step") ?: 1.0)
                .takeIf { it > 0.0 }
                ?.coerceAtMost(span)
                ?: 1.0.coerceAtMost(span)
            val ends = fObj.array("ends")
                ?.takeIf { it.size == 2 }
                ?.let { arr ->
                    val left = (arr[0] as? JsonPrimitive)?.contentOrNull?.let { GenUiSafetyFilter.cleanDisplayText(it, 20) }
                    val right = (arr[1] as? JsonPrimitive)?.contentOrNull?.let { GenUiSafetyFilter.cleanDisplayText(it, 20) }
                    if (!left.isNullOrEmpty() && !right.isNullOrEmpty()) left to right else null
                }

            val valEl = fObj["value"]
            val initialSelected = when (valEl) {
                is JsonArray -> valEl.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { s -> s.isNotEmpty() } }
                is JsonPrimitive -> valEl.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }?.let(::listOf).orEmpty()
                else -> emptyList()
            }
            val initialText = (valEl as? JsonPrimitive)?.contentOrNull?.let {
                GenUiSafetyFilter.cleanDisplayText(it, maxLength = 500, singleLine = fObj.bool("multiline") != true)
            }.orEmpty()
            val initialNum = (fObj.finiteDouble("value") ?: min).coerceIn(min, max)

            FormFieldSpec(
                id = id,
                label = label,
                kind = kind,
                group = fObj.str("group", maxLength = 40),
                required = fObj.bool("required") == true,
                placeholder = fObj.str("placeholder", maxLength = 60),
                multiline = fObj.bool("multiline") == true,
                unit = fObj.str("unit", maxLength = 20),
                options = options,
                min = min,
                max = max,
                step = step,
                ends = ends,
                initialText = initialText,
                initialSelected = initialSelected,
                initialNumber = initialNum,
            )
        }
        if (fields.isEmpty()) return drop(diagnostics, path, "form has no valid fields")
        val formId = obj.str("id", maxLength = 40) ?: "form"
        val title = obj.str("title", maxLength = 80)
        return GenUiBlock.Form(
            id = formId,
            title = title,
            submitLabel = obj.firstText("submit", "button", maxLength = 32) ?: "Send",
            fields = fields,
            stateKey = "form:$formId:$path",
            path = path,
            align = align,
            textAlign = textAlign,
        )
    }

    private fun parseCalculator(
        obj: JsonObject,
        path: String,
        align: GenUiAlign?,
        textAlign: GenUiAlign?,
        diagnostics: MutableList<String>,
    ): GenUiBlock? {
        val rawInputs = obj.array("inputs") ?: return drop(diagnostics, path, "calculator needs inputs")
        val seenIds = mutableSetOf<String>()
        val inputs = rawInputs.take(6).mapNotNull { el ->
            parseCalcInput(el as? JsonObject, seenIds)
        }
        if (inputs.isEmpty()) return drop(diagnostics, path, "calculator has no valid inputs")
        val outputs = obj.array("outputs")
            .orEmpty()
            .take(6)
            .mapNotNull { el ->
                val oObj = el as? JsonObject ?: return@mapNotNull null
                val label = oObj.firstText("label", "title", maxLength = 80) ?: return@mapNotNull null
                val formula = oObj.rawStr("formula")?.trim()?.takeIf { it.isNotEmpty() && it.length <= 300 }
                    ?: return@mapNotNull null
                CalcOutputSpec(
                    label = label,
                    formula = formula,
                    unit = oObj.str("unit", maxLength = 20),
                )
            }
        val calcChart = (obj["chart"] as? JsonObject)?.let { parseCalcChart(it) }
        val title = obj.str("title", maxLength = 80)
        return GenUiBlock.Calculator(
            title = title,
            inputs = inputs,
            outputs = outputs,
            chart = calcChart,
            stateKey = "calc:$path:${inputs.joinToString(",") { it.id }}",
            path = path,
            align = align,
            textAlign = textAlign,
        )
    }

    private fun parseCalcInput(inObj: JsonObject?, seenIds: MutableSet<String>): CalcInputSpec? {
        if (inObj == null) return null
        val id = (inObj.rawStr("id") ?: inObj.rawStr("name"))?.trim()
            ?.takeIf { Regex("^[A-Za-z_][A-Za-z0-9_]{0,23}$").matches(it) }
            ?: return null
        if (!seenIds.add(id)) return null
        val min = (inObj.finiteDouble("min") ?: 0.0).coerceIn(-SLIDER_BOUND_ABS, SLIDER_BOUND_ABS)
        val explicitVal = inObj.finiteDouble("value")?.coerceIn(-SLIDER_BOUND_ABS, SLIDER_BOUND_ABS)
        val defaultMax = if (explicitVal != null && explicitVal > 0.0) {
            (explicitVal * 2.0).coerceAtMost(SLIDER_BOUND_ABS)
        } else {
            100.0
        }
        val maxLimit = (min + SLIDER_MAX_SPAN).coerceAtMost(SLIDER_BOUND_ABS)
        val max = (inObj.finiteDouble("max") ?: defaultMax)
            .coerceIn(-SLIDER_BOUND_ABS, maxLimit)
            .takeIf { it > min } ?: return null
        val span = max - min
        val initial = (explicitVal ?: min).coerceIn(min, max)
        val defaultStep = (span / 100.0).takeIf { it > 0.0 } ?: 1.0
        val step = (inObj.finiteDouble("step") ?: defaultStep)
            .takeIf { it > 0.0 }
            ?.coerceAtMost(span)
            ?: defaultStep
        return CalcInputSpec(
            id = id,
            label = inObj.firstText("label", "title", maxLength = 60) ?: id,
            min = min,
            max = max,
            step = step,
            initialValue = initial,
            unit = inObj.str("unit", maxLength = 20),
        )
    }

    private fun parseCalcChart(chartObj: JsonObject): CalcChartSpec? {
        val kind = ChartKind.fromRaw(chartObj.rawStr("kind")).takeIf {
            it == ChartKind.LINE || it == ChartKind.AREA || it == ChartKind.BAR
        } ?: ChartKind.LINE
        val xObj = chartObj["x"] as? JsonObject ?: return null
        val xName = xObj.rawStr("name")?.trim()
            ?.takeIf { Regex("^[A-Za-z_][A-Za-z0-9_]{0,23}$").matches(it) }
            ?: return null
        val fromExpr = xObj.numberOrExpr("from") ?: return null
        val toExpr = xObj.numberOrExpr("to") ?: return null
        val stepExpr = xObj.numberOrExpr("step") ?: return null
        val series = chartObj.array("series")
            .orEmpty()
            .take(3)
            .mapNotNull { el ->
                val sObj = el as? JsonObject ?: return@mapNotNull null
                val name = sObj.str("name", maxLength = 40) ?: return@mapNotNull null
                val formula = sObj.rawStr("formula")?.trim()?.takeIf { it.isNotEmpty() && it.length <= 300 }
                    ?: return@mapNotNull null
                CalcChartSeriesFormulaSpec(name = name, formula = formula)
            }
        if (series.isEmpty()) return null
        return CalcChartSpec(
            kind = kind,
            xVarName = xName,
            fromExpr = fromExpr,
            toExpr = toExpr,
            stepExpr = stepExpr,
            labelTemplate = xObj.str("label", maxLength = 40),
            unit = chartObj.str("unit", maxLength = 20),
            series = series,
        )
    }

    private fun parseSimulate(
        obj: JsonObject,
        path: String,
        align: GenUiAlign?,
        textAlign: GenUiAlign?,
        diagnostics: MutableList<String>,
    ): GenUiBlock? {
        val tObj = obj["t"] as? JsonObject ?: return drop(diagnostics, path, "simulate needs t object")
        val tName = tObj.rawStr("name")?.trim()
            ?.takeIf { Regex("^[A-Za-z_][A-Za-z0-9_]{0,23}$").matches(it) }
            ?: return drop(diagnostics, path, "simulate t needs identifier name")
        val to = tObj.finiteDouble("to")?.takeIf { it > 0.0 }
            ?: return drop(diagnostics, path, "simulate t needs to > 0")
        val step = (tObj.finiteDouble("step") ?: 1.0).takeIf { it > 0.0 && (to / it) <= 1000.0 }
            ?: return drop(diagnostics, path, "simulate t step invalid")
        val speed = (tObj.finiteDouble("speed") ?: 1.0).takeIf { it > 0.0 } ?: 1.0

        val seenIds = mutableSetOf(tName)
        val fixedValues = (obj["values"] as? JsonObject)
            ?.entries
            ?.take(8)
            ?.mapNotNull { (k, v) ->
                val num = (v as? JsonPrimitive)?.doubleOrNull?.takeIf { it.isFinite() } ?: return@mapNotNull null
                if (!seenIds.add(k)) return@mapNotNull null
                k to num
            }
            ?.toMap()
            .orEmpty()

        val inputs = obj.array("inputs")
            .orEmpty()
            .take(4)
            .mapNotNull { parseCalcInput(it as? JsonObject, seenIds) }

        val viewObj = obj["view"] as? JsonObject ?: return drop(diagnostics, path, "simulate needs view")
        val viewKind = if (viewObj.rawStr("kind") == "dots") SimViewKind.DOTS else SimViewKind.CHART
        val piles = viewObj.firstArray("piles", "series")
            .orEmpty()
            .take(3)
            .mapNotNull { el ->
                val pObj = el as? JsonObject ?: return@mapNotNull null
                val name = pObj.str("name", maxLength = 40) ?: return@mapNotNull null
                val formula = pObj.rawStr("formula")?.trim()?.takeIf { it.isNotEmpty() && it.length <= 300 }
                    ?: return@mapNotNull null
                SimPileSpec(name = name, formula = formula, adds = pObj.str("adds", maxLength = 40))
            }
        if (piles.isEmpty()) return drop(diagnostics, path, "simulate needs >= 1 pile")

        return GenUiBlock.Simulate(
            title = obj.str("title", maxLength = 80),
            unit = obj.str("unit", maxLength = 12),
            source = obj.str("source", maxLength = 120),
            timeAxis = SimTimeSpec(
                varName = tName,
                to = to,
                step = step,
                unit = tObj.str("unit", maxLength = 12),
                speed = speed,
            ),
            fixedValues = fixedValues,
            inputs = inputs,
            viewKind = viewKind,
            perDot = viewObj.finiteDouble("per")?.takeIf { it > 0.0 },
            startLabel = viewObj.str("start", maxLength = 40),
            piles = piles,
            stateKey = "sim:$path:$tName",
            path = path,
            align = align,
            textAlign = textAlign,
        )
    }

    private fun <T> drop(
        diagnostics: MutableList<String>,
        path: String,
        reason: String,
    ): T? {
        diagnostics += "$path: $reason"
        return null
    }

    private fun parseIsoLocalDate(raw: String): LocalDate? =
        runCatching { LocalDate.parse(raw.trim().take(10)) }.getOrNull()

    private fun formatHourMinute(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val t = raw.trim()
        return if (t.length >= 16 && t[10] == 'T') t.substring(11, 16) else t.take(5)
    }

    private val DEFAULT_WEEK_INITIALS = listOf("M", "T", "W", "T", "F", "S", "S")
}

private fun JsonObject.isoDatePrefix(key: String): String? {
    val raw = rawStr(key)?.trim() ?: return null
    if (raw.length < 10) return null
    val candidate = raw.substring(0, 10)
    if (raw.length > 10 && raw[10] != 'T' && raw[10] != 't' && raw[10] != ' ') {
        return null
    }
    return candidate.takeIf { Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(it) }
}

private fun JsonObject.rawStr(key: String): String? =
    (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

private fun JsonObject.str(
    key: String,
    maxLength: Int = 160,
    singleLine: Boolean = true,
): String? {
    val raw = rawStr(key) ?: return null
    return GenUiSafetyFilter.cleanDisplayText(raw, maxLength = maxLength, singleLine = singleLine)
        .ifEmpty { null }
}

private fun JsonObject.firstText(
    vararg keys: String,
    maxLength: Int = 160,
    singleLine: Boolean = true,
): String? {
    for (key in keys) {
        val found = str(key, maxLength = maxLength, singleLine = singleLine)
        if (found != null) return found
    }
    return null
}

private fun JsonObject.slug(key: String): String? {
    val raw = rawStr(key)?.trim() ?: return null
    return raw.takeIf { Regex("^[a-z][a-z0-9_-]{0,23}$").matches(it) }
}

private fun JsonObject.finiteDouble(key: String): Double? {
    val prim = this[key] as? JsonPrimitive ?: return null
    if (prim.isString) return null
    if (prim.booleanOrNull != null) return null
    return prim.doubleOrNull?.takeIf { it.isFinite() }
}

private fun JsonObject.int(key: String): Int? {
    val prim = this[key] as? JsonPrimitive ?: return null
    if (prim.isString || prim.booleanOrNull != null) return null
    return prim.intOrNull
}

private fun JsonObject.bool(key: String): Boolean? {
    val prim = this[key] as? JsonPrimitive ?: return null
    if (prim.isString) return null
    return prim.booleanOrNull
}

private fun JsonObject.array(key: String): JsonArray? =
    this[key] as? JsonArray

private fun JsonObject.firstArray(vararg keys: String): JsonArray? {
    for (key in keys) {
        val arr = this[key] as? JsonArray
        if (arr != null) return arr
    }
    return null
}

private fun JsonObject.doubleOrNullList(
    key: String,
    maxItems: Int = 200,
): List<Double?> {
    val arr = array(key) ?: return emptyList()
    return arr.take(maxItems).map { el ->
        when (el) {
            is JsonNull -> null
            is JsonPrimitive -> if (el.isString || el.booleanOrNull != null) null else el.doubleOrNull?.takeIf { it.isFinite() }
            else -> null
        }
    }
}

private fun JsonObject.numberOrExpr(key: String): String? {
    val num = finiteDouble(key)
    if (num != null) return num.toString()
    return rawStr(key)?.trim()?.takeIf { it.isNotEmpty() && it.length <= 300 }
}

private fun JsonPrimitive.asCellString(maxLength: Int): String {
    if (!isString) {
        val b = booleanOrNull
        if (b != null) return if (b) "Yes" else "No"
        val d = doubleOrNull?.takeIf { it.isFinite() }
        if (d != null) return GenUiNumberFormatter.formatNumber(d)
    }
    return GenUiSafetyFilter.cleanDisplayText(contentOrNull, maxLength = maxLength)
}

private fun JsonElement.toLegacyCellText(): String = when (this) {
    is JsonNull -> "–"
    is JsonPrimitive -> asCellString(maxLength = 120)
    else -> ""
}
