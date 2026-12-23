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

    // SYNCING too: a sync cut off half way leaves its rows there. Sending twice is safe, the server answers DUPLICATE.
    @Query("SELECT * FROM sync_mutation WHERE tenant_id = :tenantId AND status IN ('PENDING', 'SYNCING') ORDER BY client_ts ASC")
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

    /** Customers the server does not have yet. Their entries and payments must wait. */
    @Query("SELECT client_uuid FROM sync_mutation WHERE tenant_id = :tenantId AND mutation_type = 'DEBTOR_CREATE' AND status != 'APPLIED'")
    suspend fun getUnsavedDebtorIds(tenantId: String): List<String>

    @Query("SELECT * FROM sync_mutation WHERE tenant_id = :tenantId AND mutation_type = 'DEBTOR_CREATE' AND status = 'REJECTED' ORDER BY client_ts ASC")
    fun observeRefusedDebtors(tenantId: String): Flow<List<SyncMutationEntity>>

    @Query("UPDATE sync_mutation SET status = 'PENDING' WHERE tenant_id = :tenantId AND mutation_type = 'DEBTOR_CREATE' AND status = 'REJECTED'")
    suspend fun retryRefusedDebtors(tenantId: String)

    /** The customer was deleted, so nothing about them needs sending. */
    @Query("DELETE FROM sync_mutation WHERE tenant_id = :tenantId AND (client_uuid = :debtorId OR payload_json LIKE '%\"debtor_id\":\"' || :debtorId || '\"%')")
    suspend fun deleteForDebtor(tenantId: String, debtorId: String)

    @Query("SELECT COUNT(*) FROM sync_mutation WHERE tenant_id = :tenantId AND status IN ('PENDING', 'SYNCING')")
    fun countPending(tenantId: String): Flow<Int>

    @Query("SELECT * FROM sync_mutation WHERE client_uuid = :clientUuid")
    suspend fun findByClientUuid(clientUuid: String): SyncMutationEntity?

    @Query("DELETE FROM sync_mutation WHERE tenant_id = :tenantId")
    suspend fun clearForTenant(tenantId: String)
}
