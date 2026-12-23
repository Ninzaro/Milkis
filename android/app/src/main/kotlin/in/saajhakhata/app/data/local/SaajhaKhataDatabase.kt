package `in`.saajhakhata.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import `in`.saajhakhata.app.data.local.dao.DebtorDao
import `in`.saajhakhata.app.data.local.dao.ItemDao
import `in`.saajhakhata.app.data.local.dao.LedgerEntryDao
import `in`.saajhakhata.app.data.local.dao.PaymentDao
import `in`.saajhakhata.app.data.local.dao.SyncMutationDao
import `in`.saajhakhata.app.data.local.dao.SyncStateDao
import `in`.saajhakhata.app.data.local.entity.DebtorEntity
import `in`.saajhakhata.app.data.local.entity.ItemEntity
import `in`.saajhakhata.app.data.local.entity.LedgerEntryEntity
import `in`.saajhakhata.app.data.local.entity.PaymentEntity
import `in`.saajhakhata.app.data.local.entity.SyncMutationEntity
import `in`.saajhakhata.app.data.local.entity.SyncStateEntity

@Database(
    entities = [
        SyncMutationEntity::class,
        LedgerEntryEntity::class,
        ItemEntity::class,
        DebtorEntity::class,
        PaymentEntity::class,
        SyncStateEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class SaajhaKhataDatabase : RoomDatabase() {

    abstract fun syncMutationDao(): SyncMutationDao
    abstract fun ledgerEntryDao(): LedgerEntryDao
    abstract fun itemDao(): ItemDao
    abstract fun debtorDao(): DebtorDao
    abstract fun paymentDao(): PaymentDao
    abstract fun syncStateDao(): SyncStateDao

    companion object {
        private const val DB_NAME = "saajhakhata.db"

        @Volatile
        private var INSTANCE: SaajhaKhataDatabase? = null

        fun getInstance(context: Context): SaajhaKhataDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    SaajhaKhataDatabase::class.java,
                    DB_NAME
                )
                    // No destructive fallback: it would erase records that are not synced yet.
                    // Raising the version needs a Migration, written from the files in app/schemas.
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
