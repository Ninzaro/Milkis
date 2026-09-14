package `in`.saajhakhata.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import `in`.saajhakhata.app.data.local.entity.SyncStateEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SyncStateDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(state: SyncStateEntity)

    @Query("SELECT * FROM sync_state WHERE tenant_id = :tenantId")
    suspend fun getSyncState(tenantId: String): SyncStateEntity?

    @Query("SELECT * FROM sync_state WHERE tenant_id = :tenantId")
    fun observeSyncState(tenantId: String): Flow<SyncStateEntity?>

    @Query("UPDATE sync_state SET sync_rev = :syncRev, last_pulled_at = :lastPulledAt WHERE tenant_id = :tenantId")
    suspend fun updateRev(tenantId: String, syncRev: Long, lastPulledAt: Long)

    @Query("DELETE FROM sync_state WHERE tenant_id = :tenantId")
    suspend fun clearForTenant(tenantId: String)
}
