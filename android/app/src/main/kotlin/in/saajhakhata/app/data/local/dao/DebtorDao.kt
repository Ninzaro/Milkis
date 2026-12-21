package `in`.saajhakhata.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import `in`.saajhakhata.app.data.local.entity.DebtorEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DebtorDao {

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
