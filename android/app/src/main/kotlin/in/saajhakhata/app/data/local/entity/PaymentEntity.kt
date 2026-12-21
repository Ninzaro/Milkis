package `in`.saajhakhata.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "payment",
    indices = [
        Index(value = ["tenant_id", "debtor_id"]),
        Index(value = ["client_uuid"])
    ]
)
data class PaymentEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "tenant_id")
    val tenantId: String,

    @ColumnInfo(name = "debtor_id")
    val debtorId: String,

    @ColumnInfo(name = "amount_paise")
    val amountPaise: Long,

    @ColumnInfo(name = "status")
    val status: String = STATUS_POSTED,

    @ColumnInfo(name = "method")
    val method: String = METHOD_CASH,

    @ColumnInfo(name = "note")
    val note: String? = null,

    @ColumnInfo(name = "client_uuid")
    val clientUuid: String? = null,

    @ColumnInfo(name = "sync_status")
    val syncStatus: String = SYNC_STATUS_SYNCED,

    @ColumnInfo(name = "posted_at")
    val postedAt: Long,

    @ColumnInfo(name = "created_at")
    val createdAt: Long,

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long
) {
    companion object {
        const val STATUS_POSTED = "POSTED"
        const val STATUS_LINK_OPEN = "LINK_OPEN"
        const val STATUS_FAILED = "FAILED"
        const val STATUS_VOID_LINK = "VOID_LINK"

        const val METHOD_CASH = "CASH"
        const val METHOD_UPI_GATEWAY = "UPI_GATEWAY"
        const val METHOD_REFUND = "REFUND"

        const val SYNC_STATUS_PENDING = "PENDING_SYNC"
        const val SYNC_STATUS_SYNCED = "SYNCED"
        const val SYNC_STATUS_REJECTED = "REJECTED"
    }
}
