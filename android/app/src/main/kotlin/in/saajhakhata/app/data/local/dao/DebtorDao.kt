package `in`.saajhakhata.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import `in`.saajhakhata.app.data.local.entity.DebtorEntity
import kotlinx.coroutines.flow.Flow

data class DebtorDueTuple(
    val debtor_id: String,
    val due_paise: Long
)

@Dao
interface DebtorDao {

    /** What each customer owes: the balance from before this phone's records, plus billed, less paid. */
    @Query("""
        SELECT d.id AS debtor_id,
               d.balance_paise
               + (SELECT COALESCE(SUM(e.amount_paise), 0) FROM ledger_entry e
                   WHERE e.tenant_id = d.tenant_id AND e.debtor_id = d.id
                     AND e.confirm_state NOT IN ('VOIDED', 'SUPERSEDED')
                     AND e.sync_status != 'CONFLICT')
               - (SELECT COALESCE(SUM(p.amount_paise), 0) FROM payment p
                   WHERE p.tenant_id = d.tenant_id AND p.debtor_id = d.id AND p.status = 'POSTED')
               AS due_paise
        FROM debtor d
        WHERE d.tenant_id = :tenantId AND d.is_active = 1
    """)
    fun observeDues(tenantId: String): Flow<List<DebtorDueTuple>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(debtor: DebtorEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(debtors: List<DebtorEntity>)

    @Query("SELECT * FROM debtor WHERE tenant_id = :tenantId AND is_active = 1 ORDER BY route_seq ASC, name ASC")
    fun observeActiveDebtors(tenantId: String): Flow<List<DebtorEntity>>

    @Query("SELECT * FROM debtor WHERE tenant_id = :tenantId AND is_active = 1 ORDER BY route_seq ASC, name ASC")
    suspend fun getActiveDebtors(tenantId: String): List<DebtorEntity>

    @Query("SELECT * FROM debtor WHERE tenant_id = :tenantId AND id = :id LIMIT 1")
    suspend fun findById(tenantId: String, id: String): DebtorEntity?

    @Query("UPDATE debtor SET balance_paise = balance_paise + :deltaPaise WHERE tenant_id = :tenantId AND id = :id")
    suspend fun updateBalance(tenantId: String, id: String, deltaPaise: Long)

    @Query("DELETE FROM debtor WHERE tenant_id = :tenantId AND id = :id")
    suspend fun delete(tenantId: String, id: String)

    @Query("DELETE FROM debtor WHERE tenant_id = :tenantId")
    suspend fun clearForTenant(tenantId: String)
}
