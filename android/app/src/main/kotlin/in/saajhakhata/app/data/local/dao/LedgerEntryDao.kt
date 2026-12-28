package `in`.saajhakhata.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import `in`.saajhakhata.app.data.local.entity.LedgerEntryEntity
import kotlinx.coroutines.flow.Flow

data class DebtorBilledTuple(
    val debtor_id: String,
    val total_billed_paise: Long
)

@Dao
interface LedgerEntryDao {

    @Query("""
        SELECT debtor_id, COALESCE(SUM(amount_paise), 0) as total_billed_paise
        FROM ledger_entry
        WHERE tenant_id = :tenantId
          AND confirm_state NOT IN ('VOIDED', 'SUPERSEDED')
          AND sync_status != 'CONFLICT'
        GROUP BY debtor_id
    """)
    suspend fun getAllDebtorBilledTotals(tenantId: String): List<DebtorBilledTuple>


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
          AND item_id = :itemId
          AND service_date = :serviceDate 
          AND confirm_state NOT IN ('VOIDED', 'SUPERSEDED') 
        LIMIT 1
    """)
    suspend fun findLiveByDebtorItemAndDate(
        tenantId: String,
        debtorId: String,
        itemId: String,
        serviceDate: String
    ): LedgerEntryEntity?

    @Query("""
        SELECT * FROM ledger_entry 
        WHERE tenant_id = :tenantId 
          AND debtor_id = :debtorId 
          AND service_date = :serviceDate 
          AND confirm_state NOT IN ('VOIDED', 'SUPERSEDED')
    """)
    fun observeLiveByDebtorAndDate(
        tenantId: String,
        debtorId: String,
        serviceDate: String
    ): Flow<List<LedgerEntryEntity>>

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
          AND debtor_id = :debtorId 
          AND service_date IN (:dates)
          AND confirm_state NOT IN ('VOIDED', 'SUPERSEDED')
        ORDER BY service_date DESC, created_at DESC
    """)
    fun observeLiveByDebtorAndDates(tenantId: String, debtorId: String, dates: List<String>): Flow<List<LedgerEntryEntity>>

    @Query("""
        SELECT * FROM ledger_entry 
        WHERE tenant_id = :tenantId 
          AND debtor_id = :debtorId 
          AND confirm_state NOT IN ('VOIDED', 'SUPERSEDED')
    """)
    suspend fun getLiveByDebtor(tenantId: String, debtorId: String): List<LedgerEntryEntity>

    @Query("""
        SELECT * FROM ledger_entry 
        WHERE tenant_id = :tenantId 
          AND debtor_id = :debtorId 
          AND service_date >= :startDate 
          AND service_date <= :endDate 
          AND confirm_state NOT IN ('VOIDED', 'SUPERSEDED')
        ORDER BY service_date DESC, created_at DESC
    """)
    fun observeLiveByDebtorBetween(tenantId: String, debtorId: String, startDate: String, endDate: String): Flow<List<LedgerEntryEntity>>

    @Query("""
        SELECT * FROM ledger_entry 
        WHERE tenant_id = :tenantId 
          AND debtor_id = :debtorId 
          AND confirm_state NOT IN ('VOIDED', 'SUPERSEDED')
        ORDER BY service_date DESC, created_at DESC
    """)
    fun observeLiveByDebtorAll(tenantId: String, debtorId: String): Flow<List<LedgerEntryEntity>>

    @Query("""
        UPDATE ledger_entry 
        SET confirm_state = 'VOIDED', 
            sync_status = 'PENDING_SYNC', 
            is_dirty = 1, 
            updated_at = :updatedAt 
        WHERE tenant_id = :tenantId AND debtor_id = :debtorId
    """)
    suspend fun voidAllForDebtor(tenantId: String, debtorId: String, updatedAt: Long = System.currentTimeMillis())

    @Query("""
        UPDATE ledger_entry 
        SET confirm_state = 'VOIDED', 
            sync_status = 'PENDING_SYNC', 
            is_dirty = 1, 
            updated_at = :updatedAt 
        WHERE tenant_id = :tenantId AND id = :id
    """)
    suspend fun voidEntry(tenantId: String, id: String, updatedAt: Long = System.currentTimeMillis())

    @Query("""
        SELECT SUM(amount_paise) FROM ledger_entry 
        WHERE tenant_id = :tenantId 
          AND debtor_id = :debtorId 
          AND service_date >= :startDate 
          AND service_date <= :endDate 
          AND confirm_state NOT IN ('VOIDED', 'SUPERSEDED')
          AND sync_status != 'CONFLICT'
    """)
    fun observeMonthTotalPaise(tenantId: String, debtorId: String, startDate: String, endDate: String): Flow<Long?>

    @Query("""
        SELECT SUM(qty_milli) FROM ledger_entry 
        WHERE tenant_id = :tenantId 
          AND debtor_id = :debtorId 
          AND service_date >= :startDate 
          AND service_date <= :endDate 
          AND confirm_state NOT IN ('VOIDED', 'SUPERSEDED')
          AND sync_status != 'CONFLICT'
    """)
    fun observeMonthTotalQtyMilli(tenantId: String, debtorId: String, startDate: String, endDate: String): Flow<Long?>

    @Query("""
        UPDATE ledger_entry 
        SET confirm_state = 'CONFIRMED', 
            sync_status = 'PENDING_SYNC', 
            is_dirty = 1, 
            updated_at = :updatedAt 
        WHERE id IN (:ids)
    """)
    suspend fun markConfirmed(ids: List<String>, updatedAt: Long)

    @Query("""
        UPDATE ledger_entry 
        SET confirm_state = 'DISPUTED', 
            sync_status = 'PENDING_SYNC', 
            is_dirty = 1, 
            updated_at = :updatedAt 
        WHERE id = :id
    """)
    suspend fun markDisputed(id: String, updatedAt: Long)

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

    /** The server did not allow the cancellation, so the delivery counts again. */
    @Query("UPDATE ledger_entry SET confirm_state = 'PENDING', updated_at = :updatedAt WHERE id = :entryId OR client_uuid = :entryId")
    suspend fun undoVoid(entryId: String, updatedAt: Long)

    @Query("DELETE FROM ledger_entry WHERE client_uuid IN (:clientUuids) AND sync_status IN ('CONFLICT', 'REJECTED')")
    suspend fun deleteRefused(clientUuids: List<String>)

    @Query("UPDATE ledger_entry SET confirm_state = 'SUPERSEDED', updated_at = :updatedAt WHERE id = :id")
    suspend fun supersede(id: String, updatedAt: Long)

    @Query("UPDATE ledger_entry SET confirm_state = :state, updated_at = :updatedAt WHERE id = :id")
    suspend fun updateConfirmState(id: String, state: String, updatedAt: Long)

    // OR REPLACE: a pull may already have stored the server's copy under this id
    @Query("""
        UPDATE OR REPLACE ledger_entry 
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

    // Voided too, so a delivery the server refused is not billed
    @Query("""
        UPDATE ledger_entry 
        SET sync_status = 'REJECTED', 
            confirm_state = 'VOIDED', 
            updated_at = :updatedAt 
        WHERE client_uuid = :clientUuid
    """)
    suspend fun updateSyncRejected(clientUuid: String, updatedAt: Long)

    @Query("""
        SELECT service_date, COALESCE(SUM(amount_paise), 0) as total_amount_paise, COUNT(*) as orders_count
        FROM ledger_entry
        WHERE tenant_id = :tenantId
          AND service_date >= :startDate
          AND service_date <= :endDate
          AND confirm_state NOT IN ('VOIDED', 'SUPERSEDED')
          AND sync_status != 'CONFLICT'
        GROUP BY service_date
        ORDER BY service_date ASC
    """)
    fun observeDailySalesBetween(tenantId: String, startDate: String, endDate: String): Flow<List<DailySalesTuple>>

    @Query("""
        SELECT COALESCE(SUM(amount_paise), 0)
        FROM ledger_entry
        WHERE tenant_id = :tenantId
          AND service_date >= :startDate
          AND service_date <= :endDate
          AND confirm_state NOT IN ('VOIDED', 'SUPERSEDED')
          AND sync_status != 'CONFLICT'
    """)
    fun observeTenantSalesBetween(tenantId: String, startDate: String, endDate: String): Flow<Long>

    @Query("""
        SELECT COUNT(*)
        FROM ledger_entry
        WHERE tenant_id = :tenantId
          AND service_date >= :startDate
          AND service_date <= :endDate
          AND confirm_state NOT IN ('VOIDED', 'SUPERSEDED')
          AND sync_status != 'CONFLICT'
    """)
    fun observeTenantOrdersCountBetween(tenantId: String, startDate: String, endDate: String): Flow<Int>

    @Query("""
        SELECT * FROM ledger_entry 
        WHERE tenant_id = :tenantId 
          AND service_date >= :startDate 
          AND service_date <= :endDate 
          AND confirm_state NOT IN ('VOIDED', 'SUPERSEDED')
        ORDER BY service_date DESC, created_at DESC
    """)
    suspend fun getTenantLiveEntriesBetween(tenantId: String, startDate: String, endDate: String): List<LedgerEntryEntity>

    @Query("""
        SELECT * FROM ledger_entry 
        WHERE tenant_id = :tenantId 
          AND confirm_state NOT IN ('VOIDED', 'SUPERSEDED')
        ORDER BY service_date DESC, created_at DESC
    """)
    suspend fun getTenantLiveEntriesAll(tenantId: String): List<LedgerEntryEntity>

    @Query("DELETE FROM ledger_entry WHERE tenant_id = :tenantId")
    suspend fun clearForTenant(tenantId: String)

    /** What was really delivered on these days, to learn each home's usual quantity. */
    @Query("""
        SELECT * FROM ledger_entry 
        WHERE tenant_id = :tenantId 
          AND service_date >= :startDate 
          AND service_date < :beforeDate 
          AND confirm_state NOT IN ('VOIDED', 'SUPERSEDED')
          AND sync_status != 'CONFLICT'
    """)
    fun observeLiveBefore(tenantId: String, startDate: String, beforeDate: String): Flow<List<LedgerEntryEntity>>

    @Query("SELECT * FROM ledger_entry WHERE tenant_id = :tenantId AND confirm_state = 'DISPUTED' ORDER BY service_date")
    fun observeDisputed(tenantId: String): Flow<List<LedgerEntryEntity>>
}

data class DailySalesTuple(
    val service_date: String,
    val total_amount_paise: Long,
    val orders_count: Int
)
