package `in`.saajhakhata.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import `in`.saajhakhata.app.data.local.entity.ItemEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ItemDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<ItemEntity>)

    @Query("SELECT * FROM item WHERE tenant_id = :tenantId AND is_active = 1 ORDER BY sku ASC")
    fun observeActiveItems(tenantId: String): Flow<List<ItemEntity>>

    @Query("SELECT * FROM item WHERE tenant_id = :tenantId AND is_active = 1 ORDER BY sku ASC")
    suspend fun getActiveItems(tenantId: String): List<ItemEntity>

    @Query("SELECT * FROM item WHERE tenant_id = :tenantId AND id = :id LIMIT 1")
    suspend fun findById(tenantId: String, id: String): ItemEntity?

    @Query("DELETE FROM item WHERE tenant_id = :tenantId")
    suspend fun clearForTenant(tenantId: String)
}
