package app.pixelmark.hylo.core.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class BrowserSessionDescriptor(
    @SerialName("session_id") val sessionId: String = "",
    val profile: String = "default",
    val url: String = "",
    val title: String = "",
    @SerialName("viewport_width") val viewportWidth: Int = 1280,
    @SerialName("viewport_height") val viewportHeight: Int = 800,
    val status: String = "active",
    @SerialName("idle_s") val idleSeconds: Double? = null,
    @SerialName("handoff_pending") val handoffPending: Boolean = false,
)

@Serializable
data class BrowserSessionsResponse(
    val sessions: List<BrowserSessionDescriptor> = emptyList(),
)

@Serializable
data class BrowserStreamMetaEvent(
    val type: String = "meta",
    val url: String = "",
    val title: String = "",
    @SerialName("is_secure") val isSecure: Boolean = true,
    @SerialName("viewport_w") val viewportWidth: Int = 1280,
    @SerialName("viewport_h") val viewportHeight: Int = 800,
    @SerialName("can_go_back") val canGoBack: Boolean = false,
    @SerialName("can_go_forward") val canGoForward: Boolean = false,
    @SerialName("focused_input_type") val focusedInputType: String = "none",
    @SerialName("controlled_by_other") val controlledByOther: Boolean = false,
    @SerialName("record_supported") val recordSupported: Boolean? = null,
    @SerialName("recording_id") val recordingId: String? = null,
    @SerialName("recording_active") val recordingActive: Boolean = false,
    @SerialName("recording_paused") val recordingPaused: Boolean = false,
    @SerialName("recording_step_count") val recordingStepCount: Int? = null,
    val error: String? = null,
)

@Serializable
data class BrowserStreamAck(
    val type: String = "ack",
    @SerialName("frame_id") val frameId: Int,
)

@Serializable
data class BrowserStreamTap(
    val type: String = "tap",
    @SerialName("x_norm") val xNorm: Double,
    @SerialName("y_norm") val yNorm: Double,
    val button: String = "left",
    @SerialName("click_count") val clickCount: Int = 1,
)

@Serializable
data class BrowserStreamScroll(
    val type: String = "scroll",
    @SerialName("x_norm") val xNorm: Double,
    @SerialName("y_norm") val yNorm: Double,
    @SerialName("delta_x") val deltaX: Double,
    @SerialName("delta_y") val deltaY: Double,
)

@Serializable
data class BrowserStreamText(
    val type: String = "text",
    val value: String,
) {
    override fun toString(): String = "BrowserStreamText(type=$type, value=[REDACTED])"
}

@Serializable
data class BrowserStreamKey(
    val type: String = "key",
    val key: String,
)

@Serializable
data class BrowserStreamNav(
    val type: String = "nav",
    val action: String,
)

@Serializable
data class BrowserStreamViewport(
    val type: String = "viewport",
    val width: Int,
    val height: Int,
    val mobile: Boolean,
)

@Serializable
data class BrowserStreamMode(
    val type: String = "mode",
    val interactive: Boolean,
)
