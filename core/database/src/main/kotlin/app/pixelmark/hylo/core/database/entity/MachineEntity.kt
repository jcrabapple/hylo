package app.pixelmark.hylo.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import app.pixelmark.hylo.core.protocol.AuthKind

/**
 * Room v1 record for a paired Hermes Gateway Webapp host (`Section 4`, `D12`).
 * Contains zero tokens, PKCE verifiers, tickets, or custom header secrets.
 */
@Entity(tableName = "machines")
data class MachineEntity(
    @PrimaryKey
    val machineId: String,
    val displayName: String,
    val baseUrl: String,
    val authKind: AuthKind,
    val authProviderName: String,
    val allowPrivateCleartext: Boolean,
    val activeProfileName: String = DEFAULT_PROFILE_NAME,
    val isPrimary: Boolean = false,
    val lastConnectedAtEpochMs: Long? = null,
    val createdAtEpochMs: Long,
    val clientCertAlias: String? = null,
) {
    companion object {
        const val DEFAULT_PROFILE_NAME: String = "default"
    }
}
