package `in`.saajhakhata.app.data.local

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** An app update must not lose what the vendor has written. */
@RunWith(AndroidJUnit4::class)
class MigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), SaajhaKhataDatabase::class.java)

    @Test
    fun version1To2KeepsRecordsAndAsksForAFreshSnapshot() {
        helper.createDatabase("migration-test", 1).use {
            it.execSQL("INSERT INTO sync_state (tenant_id, sync_rev) VALUES ('t', 41)")
            it.execSQL(
                "INSERT INTO payment (id, tenant_id, debtor_id, amount_paise, status, method, sync_status, posted_at, created_at, updated_at) " +
                    "VALUES ('p', 't', 'd', 5000, 'POSTED', 'CASH', 'PENDING_SYNC', 1, 1, 1)"
            )
        }
        // Also compares the result with what Room expects
        val db = helper.runMigrationsAndValidate("migration-test", 2, true, SaajhaKhataDatabase.MIGRATION_1_2)
        db.query("SELECT amount_paise FROM payment").use {
            assertTrue(it.moveToFirst())
            assertEquals(5000, it.getInt(0))
        }
        db.query("SELECT sync_rev FROM sync_state").use {
            assertTrue(it.moveToFirst())
            assertEquals(0, it.getInt(0))
        }
    }
}
