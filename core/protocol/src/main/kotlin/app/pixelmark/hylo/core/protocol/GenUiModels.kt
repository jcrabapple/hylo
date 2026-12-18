package app.pixelmark.hylo.core.protocol

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.descriptors.element
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

@Serializable(with = GenUiBoardLinkSerializer::class)
data class GenUiBoardLink(
    val id: String,
    val note: String? = null,
)

object GenUiBoardLinkSerializer : KSerializer<GenUiBoardLink> {
    override val descriptor: SerialDescriptor = buildClassSerialDescriptor("GenUiBoardLink") {
        element<String>("id")
        element<String?>("note", isOptional = true)
    }

    override fun deserialize(decoder: Decoder): GenUiBoardLink {
        val jsonDecoder = decoder as? JsonDecoder
            ?: return GenUiBoardLink(id = decoder.decodeString())
        return when (val element = jsonDecoder.decodeJsonElement()) {
            is JsonPrimitive -> GenUiBoardLink(id = element.contentOrNull.orEmpty())
            is JsonObject -> GenUiBoardLink(
                id = (element["id"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                note = (element["note"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() },
            )
            else -> GenUiBoardLink(id = "")
        }
    }

    override fun serialize(encoder: Encoder, value: GenUiBoardLink) {
        val jsonEncoder = encoder as? JsonEncoder
        if (jsonEncoder != null) {
            jsonEncoder.encodeJsonElement(
                buildJsonObject {
                    put("id", value.id)
                    if (!value.note.isNullOrBlank()) {
                        put("note", value.note)
                    }
                },
            )
        } else {
            encoder.encodeString(value.id)
        }
    }
}

@Serializable(with = GenUiFollowUpSerializer::class)
data class GenUiFollowUp(
    val label: String,
    val run: String,
)

object GenUiFollowUpSerializer : KSerializer<GenUiFollowUp> {
    override val descriptor: SerialDescriptor = buildClassSerialDescriptor("GenUiFollowUp") {
        element<String>("label")
        element<String>("run")
    }

    override fun deserialize(decoder: Decoder): GenUiFollowUp {
        val jsonDecoder = decoder as? JsonDecoder
            ?: return GenUiFollowUp(label = "", run = "")
        val obj = jsonDecoder.decodeJsonElement() as? JsonObject
            ?: return GenUiFollowUp(label = "", run = "")
        val label = (obj["label"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: (obj["text"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val run = (obj["run"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: (obj["ask"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: (obj["message"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        return GenUiFollowUp(label = label, run = run)
    }

    override fun serialize(encoder: Encoder, value: GenUiFollowUp) {
        val jsonEncoder = encoder as? JsonEncoder
        if (jsonEncoder != null) {
            jsonEncoder.encodeJsonElement(
                buildJsonObject {
                    put("label", value.label)
                    put("run", value.run)
                },
            )
        }
    }
}

@Serializable
data class GenUiBoardResponse(
    val blocks: List<JsonElement> = emptyList(),
    val version: Int? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    val links: List<GenUiBoardLink>? = null,
    val align: String? = null,
    @SerialName("text_align") val textAlign: String? = null,
    @SerialName("follow_ups") val followUps: List<GenUiFollowUp>? = null,
    val stored: JsonElement? = null,
)

@Serializable
data class GenUiBoardStatePayload(
    val state: JsonObject = JsonObject(emptyMap()),
)

typealias GenUiStateRequest = GenUiBoardStatePayload

@Serializable
data class GenUiAckResponse(
    val ok: Boolean = true,
)

@Serializable
data class GenUiVersionEntry(
    val version: Int = 1,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("saved_at") val savedAt: String? = null,
    val current: Boolean = false,
)

@Serializable
data class GenUiVersionsResponse(
    val versions: List<GenUiVersionEntry> = emptyList(),
)

@Serializable
data class GenUiMarkdownResponse(
    val markdown: String = "",
)
