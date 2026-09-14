package `in`.saajhakhata.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import `in`.saajhakhata.app.data.local.entity.SyncMutationEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SyncMutationDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(mutation: SyncMutationEntity)

    @Query("SELECT * FROM sync_mutation WHERE tenant_id = :tenantId AND status = 'PENDING' ORDER BY client_ts ASC")
    suspend fun getPendingMutations(tenantId: String): List<SyncMutationEntity>

    @Query("UPDATE sync_mutation SET status = :status, tries = tries + 1, updated_at = :updatedAt WHERE client_uuid IN (:clientUuids)")
    suspend fun updateStatus(clientUuids: List<String>, status: String, updatedAt: Long)

    @Query("UPDATE sync_mutation SET status = 'APPLIED', server_id = :serverId, updated_at = :updatedAt WHERE client_uuid = :clientUuid")
    suspend fun markApplied(clientUuid: String, serverId: String?, updatedAt: Long)

    @Query("""
        UPDATE sync_mutation 
        SET status = 'CONFLICT', 
            error_code = :errorCode, 
            error_message = :errorMessage, 
            conflict_rule = :conflictRule, 
            live_entry_id = :liveEntryId, 
            updated_at = :updatedAt 
        WHERE client_uuid = :clientUuid
    """)
    suspend fun markConflict(
        clientUuid: String,
        errorCode: String?,
        errorMessage: String?,
        conflictRule: String?,
        liveEntryId: String?,
        updatedAt: Long
    )

    @Query("""
        UPDATE sync_mutation 
        SET status = 'REJECTED', 
            error_code = :errorCode, 
            error_message = :errorMessage, 
            updated_at = :updatedAt 
        WHERE client_uuid = :clientUuid
    """)
    suspend fun markRejected(
        clientUuid: String,
        errorCode: String?,
        errorMessage: String?,
        updatedAt: Long
    )

    @Query("SELECT * FROM sync_mutation WHERE tenant_id = :tenantId AND status = 'CONFLICT' ORDER BY created_at DESC")
    fun observeConflicts(tenantId: String): Flow<List<SyncMutationEntity>>

    @Query("SELECT COUNT(*) FROM sync_mutation WHERE tenant_id = :tenantId AND status = 'PENDING'")
    fun countPending(tenantId: String): Flow<Int>

    @Query("SELECT * FROM sync_mutation WHERE client_uuid = :clientUuid")
    suspend fun findByClientUuid(clientUuid: String): SyncMutationEntity?

    @Query("DELETE FROM sync_mutation WHERE tenant_id = :tenantId")
    suspend fun clearForTenant(tenantId: String)
}
