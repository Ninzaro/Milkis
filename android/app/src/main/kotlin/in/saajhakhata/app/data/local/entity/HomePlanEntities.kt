package `in`.saajhakhata.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/** A home's holiday: no delivery from [fromDate] to [toDate]. Dates are yyyy-MM-dd, so they sort as text. */
@Entity(tableName = "skip_window")
data class SkipEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "tenant_id") val tenantId: String,
    @ColumnInfo(name = "debtor_id") val debtorId: String,
    @ColumnInfo(name = "from_date") val fromDate: String,
    @ColumnInfo(name = "to_date") val toDate: String
)

/** What a home wants on one day, instead of its usual quantity. One per item and day. */
@Entity(tableName = "intent", primaryKeys = ["tenant_id", "debtor_id", "item_id", "service_date"])
data class IntentEntity(
    @ColumnInfo(name = "tenant_id") val tenantId: String,
    @ColumnInfo(name = "debtor_id") val debtorId: String,
    @ColumnInfo(name = "item_id") val itemId: String,
    @ColumnInfo(name = "service_date") val serviceDate: String,
    @ColumnInfo(name = "qty_milli") val qtyMilli: Long
)
