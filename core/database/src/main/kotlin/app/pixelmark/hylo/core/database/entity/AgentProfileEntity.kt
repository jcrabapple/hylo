package app.pixelmark.hylo.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import app.pixelmark.hylo.core.protocol.ProfileDescriptor
import java.util.Locale
import kotlin.math.roundToLong

/**
 * Deterministic defaults for per-Agent HCT seed color and MaterialShapes polygon ID,
 * aligned with Hylo Wave 1 Atelier Switchboard tokens (`docs/creative/DIRECTION-wave1-m3e.md`).
 */
object AgentIdentityDefaults {
    const val IRIS_RELAY_ARGB: Int = 0xFF6246EA.toInt()
    const val COPPER_SPARK_ARGB: Int = 0xFFD15B24.toInt()
    const val OCHRE_SIGNAL_ARGB: Int = 0xFFB86B00.toInt()
    const val MOSS_STUDIO_ARGB: Int = 0xFF4B7A1F.toInt()
    const val JADE_CANOPY_ARGB: Int = 0xFF1F7A5A.toInt()
    const val PETROL_TEAL_ARGB: Int = 0xFF007A87.toInt()
    const val PLUM_EDITORIAL_ARGB: Int = 0xFF9E2A6B.toInt()
    const val SLATE_DAEMON_ARGB: Int = 0xFF4F5D75.toInt()

    val CuratedSeedArgbs: List<Int> = listOf(
        IRIS_RELAY_ARGB,
        COPPER_SPARK_ARGB,
        OCHRE_SIGNAL_ARGB,
        MOSS_STUDIO_ARGB,
        JADE_CANOPY_ARGB,
        PETROL_TEAL_ARGB,
        PLUM_EDITORIAL_ARGB,
        SLATE_DAEMON_ARGB,
    )

    const val DEFAULT_SHAPE_ID: String = "COOKIE_9"

    val CuratedShapeIds: List<String> = listOf(
        "COOKIE_9",
        "SUNNY",
        "SOFT_BURST",
        "CLOVER_4",
        "PILL",
        "PENTAGON",
        "GEM",
        "ARCH",
        "OVAL",
        "SLANTED",
        "FLOWER",
        "HEART",
    )

    fun defaultSeedArgbForProfile(profileName: String): Int {
        if (profileName == MachineEntity.DEFAULT_PROFILE_NAME) {
            return IRIS_RELAY_ARGB
        }
        val bucket = (profileName.hashCode() and Int.MAX_VALUE) % CuratedSeedArgbs.size
        return CuratedSeedArgbs[bucket]
    }

    fun defaultShapeIdForProfile(profileName: String): String {
        if (profileName == MachineEntity.DEFAULT_PROFILE_NAME) {
            return DEFAULT_SHAPE_ID
        }
        val bucket = (profileName.hashCode() and Int.MAX_VALUE) % CuratedShapeIds.size
        return CuratedShapeIds[bucket]
    }
}

/**
 * Room v1 cached Agent profile for a paired machine (`Section 4`).
 * Composite primary key `(machineId, profileName)` with `ON DELETE CASCADE` on `machines`.
 */
@Entity(
    tableName = "agent_profiles",
    primaryKeys = ["machineId", "profileName"],
    foreignKeys = [
        ForeignKey(
            entity = MachineEntity::class,
            parentColumns = ["machineId"],
            childColumns = ["machineId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["machineId"]),
    ],
)
data class AgentProfileEntity(
    val machineId: String,
    val profileName: String,
    val displayName: String,
    val description: String,
    val modelName: String,
    val providerName: String,
    val seedColorArgb: Int,
    val shapeId: String,
    val isActiveOnHost: Boolean,
    val updatedAtEpochMs: Long,
    val canonicalSessionId: String? = null,
    val canonicalSessionTitle: String? = null,
    val canonicalSessionLastActiveMs: Long? = null,
    val botTitle: String? = null,
    val pinnedBoardId: String? = null,
    val isPinned: Boolean = false,
    val isHidden: Boolean = false,
) {
    fun displayLabel(): String = formatDefaultProfileDisplayName(profileName, displayName)

    companion object {
        private val UPPERCASE_ACRONYM_PROFILES: Set<String> = setOf(
            "qa", "ui", "ux", "ai", "ml", "sre", "ops", "api", "db", "ci", "cd", "ios",
        )

        fun formatDefaultProfileDisplayName(
            profileName: String,
            rawDisplayName: String = "",
        ): String {
            val cleanProfile = profileName.trim()
            val cleanRaw = rawDisplayName.trim()
            val rawIsGeneric = cleanRaw.isEmpty() || cleanRaw.equals(cleanProfile, ignoreCase = true)
            if (!rawIsGeneric) {
                return cleanRaw
            }
            if (cleanProfile.isEmpty()) return ""
            return cleanProfile.split(Regex("[_\\-\\s]+"))
                .filter { it.isNotBlank() }
                .joinToString(" ") { token ->
                    if (token.lowercase(Locale.ROOT) in UPPERCASE_ACRONYM_PROFILES) {
                        token.uppercase(Locale.ROOT)
                    } else {
                        token.lowercase(Locale.ROOT).replaceFirstChar { ch -> ch.uppercase() }
                    }
                }
        }

        fun fromProtocolDescriptor(
            machineId: String,
            descriptor: ProfileDescriptor,
            updatedAtEpochMs: Long = System.currentTimeMillis(),
        ): AgentProfileEntity {
            val resolvedDisplayName = formatDefaultProfileDisplayName(
                profileName = descriptor.name,
                rawDisplayName = descriptor.displayName,
            )
            val canonical = descriptor.canonicalSession
            val resolvedCanonicalId = canonical?.resolvedId?.trim()?.takeIf { it.isNotEmpty() }
                ?: canonical?.id?.trim()?.takeIf { it.isNotEmpty() }
            val resolvedCanonicalTitle = canonical?.title?.trim()?.takeIf { it.isNotEmpty() }
                ?: canonical?.rootTitle?.trim()?.takeIf { it.isNotEmpty() }
            val canonicalActiveSeconds = canonical?.lastActive ?: canonical?.startedAt
            val resolvedCanonicalActiveMs = canonicalActiveSeconds?.let { (it * 1_000.0).roundToLong() }
            val resolvedBotTitle = descriptor.botTitle.trim().takeIf { it.isNotEmpty() }
            return AgentProfileEntity(
                machineId = machineId,
                profileName = descriptor.name,
                displayName = resolvedDisplayName,
                description = descriptor.description,
                modelName = descriptor.model.orEmpty(),
                providerName = descriptor.provider.orEmpty(),
                seedColorArgb = AgentIdentityDefaults.defaultSeedArgbForProfile(descriptor.name),
                shapeId = AgentIdentityDefaults.defaultShapeIdForProfile(descriptor.name),
                isActiveOnHost = descriptor.gatewayRunning || descriptor.isDefault,
                updatedAtEpochMs = updatedAtEpochMs,
                canonicalSessionId = resolvedCanonicalId,
                canonicalSessionTitle = resolvedCanonicalTitle,
                canonicalSessionLastActiveMs = resolvedCanonicalActiveMs,
                botTitle = resolvedBotTitle,
            )
        }
    }
}
