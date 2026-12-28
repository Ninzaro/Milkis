package `in`.saajhakhata.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import `in`.saajhakhata.app.data.local.entity.PaymentEntity
import kotlinx.coroutines.flow.Flow

data class DebtorPaidTuple(
    val debtor_id: String,
    val total_paid_paise: Long
)

@Dao
interface PaymentDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(payment: PaymentEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(payments: List<PaymentEntity>)

    @Query("SELECT * FROM payment WHERE id = :id LIMIT 1")
    suspend fun findById(id: String): PaymentEntity?

    @Query("SELECT * FROM payment WHERE client_uuid = :clientUuid LIMIT 1")
    suspend fun findByClientUuid(clientUuid: String): PaymentEntity?

    @Query("""
        SELECT * FROM payment 
        WHERE tenant_id = :tenantId AND debtor_id = :debtorId 
        ORDER BY posted_at DESC
    """)
    fun observePaymentsByDebtor(tenantId: String, debtorId: String): Flow<List<PaymentEntity>>

    @Query("""
        SELECT COALESCE(SUM(amount_paise), 0) FROM payment 
        WHERE tenant_id = :tenantId AND debtor_id = :debtorId AND status = 'POSTED'
    """)
    fun observeTotalPostedPaise(tenantId: String, debtorId: String): Flow<Long?>

    @Query("""
        SELECT debtor_id, COALESCE(SUM(amount_paise), 0) as total_paid_paise 
        FROM payment 
        WHERE tenant_id = :tenantId AND status = 'POSTED'
        GROUP BY debtor_id
    """)
    fun observeAllDebtorPaidTotals(tenantId: String): Flow<List<DebtorPaidTuple>>

    @Query("""
        SELECT debtor_id, COALESCE(SUM(amount_paise), 0) as total_paid_paise 
        FROM payment 
        WHERE tenant_id = :tenantId AND status = 'POSTED'
        GROUP BY debtor_id
    """)
    suspend fun getAllDebtorPaidTotals(tenantId: String): List<DebtorPaidTuple>

    @Query("SELECT * FROM payment WHERE tenant_id = :tenantId AND status = 'POSTED' ORDER BY posted_at DESC")
    fun observePosted(tenantId: String): Flow<List<PaymentEntity>>

    // OR REPLACE: a pull may already have stored the server's copy under this id
    @Query("""
        UPDATE OR REPLACE payment 
        SET id = :serverId, 
            sync_status = 'SYNCED', 
            updated_at = :updatedAt 
        WHERE client_uuid = :clientUuid
    """)
    suspend fun updateSyncSuccess(clientUuid: String, serverId: String, updatedAt: Long)

    // Failed too, so a payment the server refused does not lower the due
    @Query("""
        UPDATE payment 
        SET sync_status = 'REJECTED', 
            status = 'FAILED', 
            updated_at = :updatedAt 
        WHERE client_uuid = :clientUuid
    """)
    suspend fun updateSyncRejected(clientUuid: String, updatedAt: Long)

    @Query("DELETE FROM payment WHERE client_uuid IN (:clientUuids) AND sync_status = 'REJECTED'")
    suspend fun deleteRefused(clientUuids: List<String>)

    @Query("DELETE FROM payment WHERE tenant_id = :tenantId AND debtor_id = :debtorId")
    suspend fun deleteForDebtor(tenantId: String, debtorId: String)

    @Query("DELETE FROM payment WHERE tenant_id = :tenantId")
    suspend fun clearForTenant(tenantId: String)
}
