package `in`.saajhakhata.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import `in`.saajhakhata.app.data.local.entity.IntentEntity
import `in`.saajhakhata.app.data.local.entity.SkipEntity
import kotlinx.coroutines.flow.Flow

/** Holidays and orders that homes tell the dairy about. */
@Dao
interface HomePlanDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSkips(skips: List<SkipEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertIntents(intents: List<IntentEntity>)

    @Query("SELECT * FROM skip_window WHERE tenant_id = :tenantId AND to_date >= :from ORDER BY from_date")
    fun observeSkips(tenantId: String, from: String): Flow<List<SkipEntity>>

    @Query("SELECT * FROM intent WHERE tenant_id = :tenantId AND service_date >= :from ORDER BY service_date")
    fun observeIntents(tenantId: String, from: String): Flow<List<IntentEntity>>

    @Query("DELETE FROM skip_window WHERE id = :id")
    suspend fun deleteSkip(id: String)

    @Query("DELETE FROM intent WHERE tenant_id = :tenantId AND debtor_id = :debtorId AND item_id = :itemId AND service_date = :serviceDate")
    suspend fun deleteIntent(tenantId: String, debtorId: String, itemId: String, serviceDate: String)

    @Query("DELETE FROM skip_window WHERE tenant_id = :tenantId AND debtor_id = :debtorId")
    suspend fun deleteSkipsOf(tenantId: String, debtorId: String)

    @Query("DELETE FROM intent WHERE tenant_id = :tenantId AND debtor_id = :debtorId")
    suspend fun deleteIntentsOf(tenantId: String, debtorId: String)
}
