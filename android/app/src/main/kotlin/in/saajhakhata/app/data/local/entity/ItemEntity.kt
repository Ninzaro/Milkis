package `in`.saajhakhata.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.Locale

/**
 * Local mirror of item catalog.
 */
@Entity(
    tableName = "item",
    indices = [
        Index(value = ["tenant_id", "sku"], unique = true)
    ]
)
data class ItemEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "tenant_id")
    val tenantId: String,

    @ColumnInfo(name = "sku")
    val sku: String,

    @ColumnInfo(name = "name")
    val name: String,

    @ColumnInfo(name = "unit_code")
    val unitCode: String,

    @ColumnInfo(name = "step_milli")
    val stepMilli: Long,

    @ColumnInfo(name = "default_rate_paise")
    val defaultRatePaise: Long,

    @ColumnInfo(name = "max_qty_milli")
    val maxQtyMilli: Long? = null,

    @ColumnInfo(name = "stock_qty_milli")
    val stockQtyMilli: Long? = null,

    @ColumnInfo(name = "is_active")
    val isActive: Boolean = true
) {
    /** The product a dairy starts with. It comes first wherever products are listed. */
    val isMilk: Boolean get() = sku.startsWith("milk", ignoreCase = true)

    /** The starting products are called "दूध (Milk)". On screen each language shows its own half. */
    fun label(language: String = Locale.getDefault().language): String {
        val halves = TWO_NAMES.matchEntire(name) ?: return name
        return halves.groupValues[if (language == "hi") 1 else 2]
    }

    private companion object {
        val TWO_NAMES = Regex("""(.*[\u0900-\u097F].*?)\s*\(([^()]*[A-Za-z][^()]*)\)""")
    }
}
