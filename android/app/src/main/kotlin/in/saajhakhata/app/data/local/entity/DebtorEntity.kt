package `in`.saajhakhata.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Local mirror of debtor/customer with route sequence and balance.
 */
@Entity(
    tableName = "debtor",
    indices = [
        Index(value = ["tenant_id", "route_seq"]),
        Index(value = ["tenant_id", "name"])
    ]
)
data class DebtorEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "tenant_id")
    val tenantId: String,

    @ColumnInfo(name = "name")
    val name: String,

    @ColumnInfo(name = "phone")
    val phone: String? = null,

    @ColumnInfo(name = "route_seq")
    val routeSeq: Int = 0,

    /** Owed before the entries and payments stored on this phone. See DebtorDao.observeDues for the full amount. */
    @ColumnInfo(name = "balance_paise")
    val balancePaise: Long = 0L,

    @ColumnInfo(name = "is_active")
    val isActive: Boolean = true
)
