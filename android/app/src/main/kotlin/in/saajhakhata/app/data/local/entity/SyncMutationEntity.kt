package `in`.saajhakhata.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Local offline mutation log.
 *
 * References: docs/design.md §11 (line 543), K7.
 * Mirrors sync_mutation(client_uuid PK, type, payload_json, base_row_version, client_ts, status, tries).
 */
@Entity(
    tableName = "sync_mutation",
    indices = [
        Index(value = ["tenant_id", "status"]),
        Index(value = ["client_ts"])
    ]
)
data class SyncMutationEntity(
    @PrimaryKey
    @ColumnInfo(name = "client_uuid")
    val clientUuid: String,

    @ColumnInfo(name = "tenant_id")
    val tenantId: String,

    @ColumnInfo(name = "mutation_type")
    val mutationType: String,

    @ColumnInfo(name = "service_date")
    val serviceDate: String? = null,

    @ColumnInfo(name = "payload_json")
    val payloadJson: String,

    @ColumnInfo(name = "payload_hash")
    val payloadHash: String,

    @ColumnInfo(name = "base_row_version")
    val baseRowVersion: Long? = null,

    @ColumnInfo(name = "client_ts")
    val clientTs: Long,

    @ColumnInfo(name = "status")
    val status: String = STATUS_PENDING,

    @ColumnInfo(name = "error_code")
    val errorCode: String? = null,

    @ColumnInfo(name = "error_message")
    val errorMessage: String? = null,

    @ColumnInfo(name = "conflict_rule")
    val conflictRule: String? = null,

    @ColumnInfo(name = "live_entry_id")
    val liveEntryId: String? = null,

    @ColumnInfo(name = "server_id")
    val serverId: String? = null,

    @ColumnInfo(name = "tries")
    val tries: Int = 0,

    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis(),

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long = System.currentTimeMillis()
) {
    companion object {
        const val STATUS_PENDING = "PENDING"
        const val STATUS_SYNCING = "SYNCING"
        const val STATUS_APPLIED = "APPLIED"
        const val STATUS_CONFLICT = "CONFLICT"
        const val STATUS_REJECTED = "REJECTED"

        const val TYPE_DEBTOR_CREATE = "DEBTOR_CREATE"
        const val TYPE_DEBTOR_DELETE = "DEBTOR_DELETE"
        const val TYPE_ENTRY_VOID = "ENTRY_VOID"
        const val TYPE_ENTRY_ACTUAL = "ENTRY_ACTUAL"
        const val TYPE_SKIP_UPSERT = "SKIP_UPSERT"
        const val TYPE_SKIP_DELETE = "SKIP_DELETE"
        const val TYPE_INTENT_UPSERT = "INTENT_UPSERT"
        const val TYPE_INTENT_DELETE = "INTENT_DELETE"
        const val TYPE_PAYMENT_CASH = "PAYMENT_CASH"
        const val TYPE_ENTRY_CONFIRM = "ENTRY_CONFIRM"
        const val TYPE_ENTRY_DISPUTE = "ENTRY_DISPUTE"
    }
}
