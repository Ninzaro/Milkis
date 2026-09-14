package `in`.saajhakhata.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import `in`.saajhakhata.app.data.local.entity.LedgerEntryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface LedgerEntryDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: LedgerEntryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entries: List<LedgerEntryEntity>)

    @Query("""
        SELECT * FROM ledger_entry 
        WHERE tenant_id = :tenantId 
          AND debtor_id = :debtorId 
          AND service_date = :serviceDate 
          AND confirm_state NOT IN ('VOIDED', 'SUPERSEDED') 
        LIMIT 1
    """)
    suspend fun findLiveByDebtorAndDate(tenantId: String, debtorId: String, serviceDate: String): LedgerEntryEntity?

    @Query("""
        SELECT * FROM ledger_entry 
        WHERE tenant_id = :tenantId 
          AND debtor_id = :debtorId 
        ORDER BY service_date DESC, created_at DESC 
        LIMIT :limit
    """)
    fun observeRecentByDebtor(tenantId: String, debtorId: String, limit: Int = 62): Flow<List<LedgerEntryEntity>>

    @Query("""
        SELECT * FROM ledger_entry 
        WHERE tenant_id = :tenantId 
          AND service_date = :serviceDate 
          AND confirm_state NOT IN ('VOIDED', 'SUPERSEDED')
    """)
    fun observeLiveByDate(tenantId: String, serviceDate: String): Flow<List<LedgerEntryEntity>>

    @Query("SELECT * FROM ledger_entry WHERE id = :id")
    suspend fun findById(id: String): LedgerEntryEntity?

    @Query("SELECT * FROM ledger_entry WHERE client_uuid = :clientUuid LIMIT 1")
    suspend fun findByClientUuid(clientUuid: String): LedgerEntryEntity?

    @Query("UPDATE ledger_entry SET confirm_state = 'SUPERSEDED', updated_at = :updatedAt WHERE id = :id")
    suspend fun supersede(id: String, updatedAt: Long)

    @Query("UPDATE ledger_entry SET confirm_state = :state, updated_at = :updatedAt WHERE id = :id")
    suspend fun updateConfirmState(id: String, state: String, updatedAt: Long)

    @Query("""
        UPDATE ledger_entry 
        SET id = :serverId, 
            amount_paise = :amountPaise, 
            rate_paise = :ratePaise, 
            row_version = :newRowVersion, 
            sync_status = 'SYNCED', 
            is_dirty = 0, 
            updated_at = :updatedAt 
        WHERE client_uuid = :clientUuid
    """)
    suspend fun updateSyncSuccess(
        clientUuid: String,
        serverId: String,
        amountPaise: Long,
        ratePaise: Long,
        newRowVersion: Long,
        updatedAt: Long
    )

    @Query("""
        UPDATE ledger_entry 
        SET sync_status = 'CONFLICT', 
            updated_at = :updatedAt 
        WHERE client_uuid = :clientUuid
    """)
    suspend fun updateSyncConflict(clientUuid: String, updatedAt: Long)

    @Query("""
        UPDATE ledger_entry 
        SET sync_status = 'REJECTED', 
            updated_at = :updatedAt 
        WHERE client_uuid = :clientUuid
    """)
    suspend fun updateSyncRejected(clientUuid: String, updatedAt: Long)

    @Query("DELETE FROM ledger_entry WHERE tenant_id = :tenantId")
    suspend fun clearForTenant(tenantId: String)
}
