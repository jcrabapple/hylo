package app.pixelmark.hylo.core.protocol

import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlin.math.roundToInt

private val FLEXIBLE_STRING_OBJECT_KEYS = listOf(
    "name",
    "slug",
    "id",
    "title",
    "label",
    "summary",
    "message",
    "text",
)

private val FLEXIBLE_NULLABLE_STRING_OBJECT_KEYS = listOf(
    "summary",
    "text",
    "message",
    "name",
    "slug",
    "id",
    "title",
    "label",
)

private val FLEXIBLE_LIST_ITEM_OBJECT_KEYS = listOf(
    "name",
    "slug",
    "profile",
    "id",
    "key",
    "label",
    "title",
    "value",
)

internal fun decodeJsonElement(decoder: Decoder): JsonElement {
    val jsonDecoder = decoder as? JsonDecoder
    return jsonDecoder?.decodeJsonElement() ?: JsonPrimitive(decoder.decodeString())
}

private fun JsonObject.firstNonBlankPrimitiveContent(keys: List<String>): String? {
    for (key in keys) {
        val primitive = this[key] as? JsonPrimitive ?: continue
        val content = primitive.content.trim()
        if (content.isNotEmpty() && !content.equals("null", ignoreCase = true)) {
            return primitive.content
        }
    }
    return null
}

internal fun decodeFlexibleString(
    element: JsonElement,
    objectKeys: List<String> = FLEXIBLE_STRING_OBJECT_KEYS,
): String = when (element) {
    JsonNull -> ""
    is JsonPrimitive -> element.content
    is JsonObject -> element.firstNonBlankPrimitiveContent(objectKeys) ?: element.toString()
    is JsonArray -> element.mapNotNull { item ->
        (item as? JsonPrimitive)?.takeUnless { it is JsonNull }?.content?.takeIf { it.isNotBlank() }
    }.joinToString(", ")
}

internal fun decodeFlexibleNullableString(element: JsonElement): String? = when (element) {
    JsonNull -> null
    is JsonPrimitive -> element.content
    is JsonObject -> element.firstNonBlankPrimitiveContent(FLEXIBLE_NULLABLE_STRING_OBJECT_KEYS)
        ?: element.toString().takeIf { it.isNotBlank() }
    is JsonArray -> element.mapNotNull { item ->
        (item as? JsonPrimitive)?.takeUnless { it is JsonNull }?.content?.takeIf { it.isNotBlank() }
    }.joinToString(", ").takeIf { it.isNotBlank() }
}

internal fun decodeFlexibleInt(element: JsonElement): Int = when (element) {
    JsonNull -> 0
    is JsonPrimitive -> {
        element.intOrNull
            ?: element.doubleOrNull?.takeIf { it.isFinite() }?.roundToInt()
            ?: run {
                val normalized = element.content.trim().lowercase()
                normalized.toIntOrNull()
                    ?: normalized.toDoubleOrNull()?.takeIf { it.isFinite() }?.roundToInt()
                    ?: when (normalized) {
                        "high", "p1" -> 1
                        "urgent", "critical", "p2" -> 2
                        "p3" -> 3
                        "low", "normal", "medium", "p0" -> 0
                        else -> 0
                    }
            }
    }
    else -> 0
}

internal fun decodeFlexibleLong(element: JsonElement): Long = when (element) {
    JsonNull -> 0L
    is JsonPrimitive -> {
        element.longOrNull
            ?: element.doubleOrNull?.takeIf { it.isFinite() }?.toLong()
            ?: element.content.trim().let { text ->
                text.toLongOrNull()
                    ?: text.toDoubleOrNull()?.takeIf { it.isFinite() }?.toLong()
                    ?: 0L
            }
    }
    else -> 0L
}

internal fun decodeFlexibleBoolean(element: JsonElement): Boolean = when (element) {
    JsonNull -> false
    is JsonPrimitive -> {
        element.booleanOrNull
            ?: element.intOrNull?.let { it != 0 }
            ?: when (element.content.trim().lowercase()) {
                "true", "1", "yes" -> true
                else -> false
            }
    }
    else -> false
}

internal fun decodeFlexibleStringList(element: JsonElement): List<String> = when (element) {
    JsonNull -> emptyList()
    is JsonArray -> element.mapNotNull { item ->
        when (item) {
            JsonNull -> null
            is JsonPrimitive -> item.content.trim().takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
            is JsonObject -> item.firstNonBlankPrimitiveContent(FLEXIBLE_LIST_ITEM_OBJECT_KEYS)?.trim()
                ?.takeIf { it.isNotEmpty() }
            is JsonArray -> decodeFlexibleStringList(item).joinToString(", ").trim().takeIf { it.isNotEmpty() }
        }
    }
    is JsonPrimitive -> {
        val raw = element.content.trim()
        if (raw.isEmpty() || raw.equals("null", ignoreCase = true)) {
            emptyList()
        } else if (raw.startsWith("[") && raw.endsWith("]")) {
            val parsed = runCatching { HyloJson.parseToJsonElement(raw) }.getOrNull()
            if (parsed != null && parsed !is JsonPrimitive) {
                decodeFlexibleStringList(parsed)
            } else {
                emptyList()
            }
        } else {
            raw.split(",").mapNotNull { token -> token.trim().takeIf { it.isNotEmpty() } }
        }
    }
    is JsonObject -> element.keys.mapNotNull { key -> key.trim().takeIf { it.isNotEmpty() } }
}

/**
 * Decodes non-null [String] tolerating `null`, numeric/boolean primitives, objects, and primitive arrays.
 */
object FlexibleStringSerializer : KSerializer<String> {
    override val descriptor: SerialDescriptor = String.serializer().descriptor

    override fun serialize(encoder: Encoder, value: String) {
        encoder.encodeString(value)
    }

    override fun deserialize(decoder: Decoder): String =
        decodeFlexibleString(decodeJsonElement(decoder))
}

/**
 * Decodes nullable [String] tolerating `null`, primitives, objects, and primitive arrays.
 */
object FlexibleNullableStringSerializer : KSerializer<String?> {
    private val delegate = String.serializer().nullable
    override val descriptor: SerialDescriptor = delegate.descriptor

    override fun serialize(encoder: Encoder, value: String?) {
        delegate.serialize(encoder, value)
    }

    override fun deserialize(decoder: Decoder): String? =
        decodeFlexibleNullableString(decodeJsonElement(decoder))
}

/**
 * Decodes [Int] tolerating `null`, floats, numeric strings, and named priority aliases.
 */
object FlexibleIntSerializer : KSerializer<Int> {
    override val descriptor: SerialDescriptor = Int.serializer().descriptor

    override fun serialize(encoder: Encoder, value: Int) {
        encoder.encodeInt(value)
    }

    override fun deserialize(decoder: Decoder): Int =
        decodeFlexibleInt(decodeJsonElement(decoder))
}

/**
 * Decodes [Long] tolerating `null`, float epochs, and numeric strings.
 */
object FlexibleLongSerializer : KSerializer<Long> {
    override val descriptor: SerialDescriptor = Long.serializer().descriptor

    override fun serialize(encoder: Encoder, value: Long) {
        encoder.encodeLong(value)
    }

    override fun deserialize(decoder: Decoder): Long =
        decodeFlexibleLong(decodeJsonElement(decoder))
}

/**
 * Decodes [Boolean] tolerating `null`, SQLite `0`/`1` integers, and boolean-like strings.
 */
object FlexibleBooleanSerializer : KSerializer<Boolean> {
    override val descriptor: SerialDescriptor = Boolean.serializer().descriptor

    override fun serialize(encoder: Encoder, value: Boolean) {
        encoder.encodeBoolean(value)
    }

    override fun deserialize(decoder: Decoder): Boolean =
        decodeFlexibleBoolean(decodeJsonElement(decoder))
}

/**
 * Decodes `List<String>` tolerating `null`, arrays containing `null`/objects, JSON-encoded string arrays,
 * comma-separated strings, and objects.
 */
object FlexibleStringListSerializer : KSerializer<List<String>> {
    private val delegate = ListSerializer(String.serializer())
    override val descriptor: SerialDescriptor = delegate.descriptor

    override fun serialize(encoder: Encoder, value: List<String>) {
        delegate.serialize(encoder, value)
    }

    override fun deserialize(decoder: Decoder): List<String> =
        decodeFlexibleStringList(decodeJsonElement(decoder))
}

/**
 * Decodes `Map<String, Int>` tolerating `null` values, float/string numbers, and non-object inputs.
 */
object FlexibleStringIntMapSerializer : KSerializer<Map<String, Int>> {
    private val delegate = MapSerializer(String.serializer(), Int.serializer())
    override val descriptor: SerialDescriptor = delegate.descriptor

    override fun serialize(encoder: Encoder, value: Map<String, Int>) {
        delegate.serialize(encoder, value)
    }

    override fun deserialize(decoder: Decoder): Map<String, Int> {
        val obj = decodeJsonElement(decoder) as? JsonObject ?: return emptyMap()
        return obj.mapValues { (_, v) -> decodeFlexibleInt(v) }
    }
}

/**
 * Decodes `Map<String, List<String>>` tolerating `null`/primitive/object entries and non-object inputs.
 */
object FlexibleStringListMapSerializer : KSerializer<Map<String, List<String>>> {
    private val delegate = MapSerializer(String.serializer(), ListSerializer(String.serializer()))
    override val descriptor: SerialDescriptor = delegate.descriptor

    override fun serialize(encoder: Encoder, value: Map<String, List<String>>) {
        delegate.serialize(encoder, value)
    }

    override fun deserialize(decoder: Decoder): Map<String, List<String>> {
        val obj = decodeJsonElement(decoder) as? JsonObject ?: return emptyMap()
        return obj.mapValues { (_, v) -> decodeFlexibleStringList(v) }
    }
}

internal fun encodeJsonElementList(
    encoder: Encoder,
    elements: List<JsonElement>,
) {
    val jsonEncoder = encoder as? JsonEncoder
    if (jsonEncoder != null) {
        jsonEncoder.encodeJsonElement(JsonArray(elements))
    }
}
