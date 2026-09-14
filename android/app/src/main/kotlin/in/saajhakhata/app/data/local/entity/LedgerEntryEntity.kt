package `in`.saajhakhata.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Local mirror of ledger_entry with sync and conflict tracking.
 *
 * References: docs/design.md §11, §21, §22.
 * Stores local optimistic actuals as PENDING_SYNC with client_uuid.
 * On OTHER_RECORDER_LIVE collision, marked as CONFLICT and NOT billed locally.
 */
@Entity(
    tableName = "ledger_entry",
    indices = [
        Index(value = ["tenant_id", "debtor_id", "service_date"]),
        Index(value = ["tenant_id", "service_date"]),
        Index(value = ["client_uuid"])
    ]
)
data class LedgerEntryEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "tenant_id")
    val tenantId: String,

    @ColumnInfo(name = "debtor_id")
    val debtorId: String,

    @ColumnInfo(name = "item_id")
    val itemId: String,

    @ColumnInfo(name = "service_date")
    val serviceDate: String,

    @ColumnInfo(name = "qty_milli")
    val qtyMilli: Long,

    @ColumnInfo(name = "rate_paise")
    val ratePaise: Long,

    @ColumnInfo(name = "amount_paise")
    val amountPaise: Long,

    @ColumnInfo(name = "confirm_state")
    val confirmState: String = STATE_PENDING,

    @ColumnInfo(name = "row_version")
    val rowVersion: Long = 1L,

    @ColumnInfo(name = "client_uuid")
    val clientUuid: String? = null,

    @ColumnInfo(name = "recorded_by_membership_id")
    val recordedByMembershipId: String? = null,

    @ColumnInfo(name = "sync_status")
    val syncStatus: String = SYNC_STATUS_SYNCED,

    @ColumnInfo(name = "is_dirty")
    val isDirty: Boolean = false,

    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis(),

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long = System.currentTimeMillis()
) {
    val isBilledLocally: Boolean
        get() = syncStatus != SYNC_STATUS_CONFLICT &&
                confirmState != STATE_VOIDED &&
                confirmState != STATE_SUPERSEDED

    companion object {
        const val STATE_PENDING = "PENDING"
        const val STATE_CONFIRMED = "CONFIRMED"
        const val STATE_AUTO_CONFIRMED = "AUTO_CONFIRMED"
        const val STATE_DISPUTED = "DISPUTED"
        const val STATE_VOIDED = "VOIDED"
        const val STATE_SUPERSEDED = "SUPERSEDED"
        const val STATE_LOCKED = "LOCKED"

        const val SYNC_STATUS_SYNCED = "SYNCED"
        const val SYNC_STATUS_PENDING_SYNC = "PENDING_SYNC"
        const val SYNC_STATUS_CONFLICT = "CONFLICT"
        const val SYNC_STATUS_REJECTED = "REJECTED"
    }
}
