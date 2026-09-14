package `in`.saajhakhata.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Local sync revision tracker per tenant.
 */
@Entity(tableName = "sync_state")
data class SyncStateEntity(
    @PrimaryKey
    @ColumnInfo(name = "tenant_id")
    val tenantId: String,

    @ColumnInfo(name = "sync_rev")
    val syncRev: Long = 0L,

    @ColumnInfo(name = "last_snapshot_at")
    val lastSnapshotAt: Long? = null,

    @ColumnInfo(name = "last_pushed_at")
    val lastPushedAt: Long? = null,

    @ColumnInfo(name = "last_pulled_at")
    val lastPulledAt: Long? = null
)
