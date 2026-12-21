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
    suspend fun insertRaw(item: ItemEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllRaw(items: List<ItemEntity>)

    @androidx.room.Transaction
    suspend fun upsert(item: ItemEntity) {
        val existing = findById(item.tenantId, item.id)
        val preservedStock = item.stockQtyMilli ?: existing?.stockQtyMilli
        insertRaw(item.copy(stockQtyMilli = preservedStock))
    }

    @androidx.room.Transaction
    suspend fun upsertAll(items: List<ItemEntity>) {
        for (item in items) {
            val existing = findById(item.tenantId, item.id)
            val preservedStock = item.stockQtyMilli ?: existing?.stockQtyMilli
            insertRaw(item.copy(stockQtyMilli = preservedStock))
        }
    }

    @Query("UPDATE item SET stock_qty_milli = :stockMilli WHERE tenant_id = :tenantId AND id = :id")
    suspend fun updateStock(tenantId: String, id: String, stockMilli: Long)

    @Query("UPDATE item SET default_rate_paise = :ratePaise, name = :name WHERE tenant_id = :tenantId AND id = :id")
    suspend fun updateDetails(tenantId: String, id: String, name: String, ratePaise: Long)

    @Query("SELECT * FROM item WHERE tenant_id = :tenantId AND is_active = 1 ORDER BY sku ASC")
    fun observeActiveItems(tenantId: String): Flow<List<ItemEntity>>

    @Query("SELECT * FROM item WHERE tenant_id = :tenantId AND is_active = 1 ORDER BY sku ASC")
    suspend fun getActiveItems(tenantId: String): List<ItemEntity>

    @Query("SELECT * FROM item WHERE tenant_id = :tenantId AND id = :id LIMIT 1")
    suspend fun findById(tenantId: String, id: String): ItemEntity?

    @Query("DELETE FROM item WHERE tenant_id = :tenantId")
    suspend fun clearForTenant(tenantId: String)
}
