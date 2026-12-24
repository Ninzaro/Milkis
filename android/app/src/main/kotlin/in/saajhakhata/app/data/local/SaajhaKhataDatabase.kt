package `in`.saajhakhata.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import `in`.saajhakhata.app.data.local.dao.DebtorDao
import `in`.saajhakhata.app.data.local.dao.HomePlanDao
import `in`.saajhakhata.app.data.local.dao.ItemDao
import `in`.saajhakhata.app.data.local.dao.LedgerEntryDao
import `in`.saajhakhata.app.data.local.dao.PaymentDao
import `in`.saajhakhata.app.data.local.dao.SyncMutationDao
import `in`.saajhakhata.app.data.local.dao.SyncStateDao
import `in`.saajhakhata.app.data.local.entity.DebtorEntity
import `in`.saajhakhata.app.data.local.entity.IntentEntity
import `in`.saajhakhata.app.data.local.entity.ItemEntity
import `in`.saajhakhata.app.data.local.entity.LedgerEntryEntity
import `in`.saajhakhata.app.data.local.entity.PaymentEntity
import `in`.saajhakhata.app.data.local.entity.SkipEntity
import `in`.saajhakhata.app.data.local.entity.SyncMutationEntity
import `in`.saajhakhata.app.data.local.entity.SyncStateEntity

@Database(
    entities = [
        SyncMutationEntity::class,
        LedgerEntryEntity::class,
        ItemEntity::class,
        DebtorEntity::class,
        PaymentEntity::class,
        SyncStateEntity::class,
        SkipEntity::class,
        IntentEntity::class
    ],
    version = 2,
    exportSchema = true
)
abstract class SaajhaKhataDatabase : RoomDatabase() {

    abstract fun syncMutationDao(): SyncMutationDao
    abstract fun ledgerEntryDao(): LedgerEntryDao
    abstract fun itemDao(): ItemDao
    abstract fun debtorDao(): DebtorDao
    abstract fun paymentDao(): PaymentDao
    abstract fun syncStateDao(): SyncStateDao
    abstract fun homePlanDao(): HomePlanDao

    companion object {
        private const val DB_NAME = "saajhakhata.db"

        /** Holidays and orders. Asks for a fresh snapshot, because the older ones were thrown away on arrival. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `skip_window` (`id` TEXT NOT NULL, `tenant_id` TEXT NOT NULL, " +
                        "`debtor_id` TEXT NOT NULL, `from_date` TEXT NOT NULL, `to_date` TEXT NOT NULL, PRIMARY KEY(`id`))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `intent` (`tenant_id` TEXT NOT NULL, `debtor_id` TEXT NOT NULL, " +
                        "`item_id` TEXT NOT NULL, `service_date` TEXT NOT NULL, `qty_milli` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`tenant_id`, `debtor_id`, `item_id`, `service_date`))"
                )
                db.execSQL("UPDATE sync_state SET sync_rev = 0")
            }
        }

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
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
