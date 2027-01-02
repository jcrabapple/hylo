package app.pixelmark.hylo.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import app.pixelmark.hylo.core.database.entity.MachineEntity

@Dao
interface MachineDao {

    @Query("SELECT * FROM machines ORDER BY isPrimary DESC, createdAtEpochMs ASC")
    fun observeMachines(): Flow<List<MachineEntity>>

    @Query("SELECT * FROM machines WHERE isPrimary = 1 ORDER BY createdAtEpochMs ASC LIMIT 1")
    fun observePrimaryMachine(): Flow<MachineEntity?>

    @Query("SELECT * FROM machines ORDER BY isPrimary DESC, createdAtEpochMs ASC")
    suspend fun listMachines(): List<MachineEntity>

    @Query("SELECT * FROM machines WHERE machineId = :machineId LIMIT 1")
    suspend fun getMachineById(machineId: String): MachineEntity?

    @Query("SELECT * FROM machines WHERE isPrimary = 1 ORDER BY createdAtEpochMs ASC LIMIT 1")
    suspend fun getPrimaryMachine(): MachineEntity?

    @Upsert
    suspend fun upsert(machine: MachineEntity)

    @Query("UPDATE machines SET isPrimary = CASE WHEN machineId = :machineId THEN 1 ELSE 0 END")
    suspend fun setPrimaryFlagExclusively(machineId: String)

    @Transaction
    suspend fun switchPrimaryMachine(machineId: String) {
        setPrimaryFlagExclusively(machineId)
    }

    @Transaction
    suspend fun upsertAsPrimary(machine: MachineEntity) {
        upsert(machine.copy(isPrimary = true))
        setPrimaryFlagExclusively(machine.machineId)
    }

    @Query("UPDATE machines SET activeProfileName = :profileName WHERE machineId = :machineId")
    suspend fun updateActiveProfile(machineId: String, profileName: String)

    @Query("UPDATE machines SET lastConnectedAtEpochMs = :connectedAtEpochMs WHERE machineId = :machineId")
    suspend fun updateLastConnected(machineId: String, connectedAtEpochMs: Long)

    @Query("UPDATE machines SET clientCertAlias = :clientCertAlias WHERE machineId = :machineId")
    suspend fun updateClientCertAlias(machineId: String, clientCertAlias: String?)

    @Query("DELETE FROM machines WHERE machineId = :machineId")
    suspend fun deleteById(machineId: String)

    @Transaction
    suspend fun deleteAndPromoteNextPrimary(machineId: String): MachineEntity? {
        val target = getMachineById(machineId)
        deleteById(machineId)
        val remaining = listMachines()
        val nextPrimary = if (target?.isPrimary == true || remaining.none { it.isPrimary }) {
            remaining.firstOrNull()?.also { candidate ->
                setPrimaryFlagExclusively(candidate.machineId)
            }
        } else {
            remaining.firstOrNull { it.isPrimary }
        }
        return nextPrimary?.let { getMachineById(it.machineId) } ?: nextPrimary
    }
}
