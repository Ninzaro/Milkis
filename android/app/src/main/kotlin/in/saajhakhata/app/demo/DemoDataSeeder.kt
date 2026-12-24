package `in`.saajhakhata.app.demo

import `in`.saajhakhata.app.data.local.SaajhaKhataDatabase
import `in`.saajhakhata.app.data.local.entity.DebtorEntity
import `in`.saajhakhata.app.data.local.entity.IntentEntity
import `in`.saajhakhata.app.data.local.entity.ItemEntity
import `in`.saajhakhata.app.data.local.entity.LedgerEntryEntity
import `in`.saajhakhata.app.data.local.entity.SkipEntity
import `in`.saajhakhata.app.network.model.RoleClaimDto
import `in`.saajhakhata.app.session.SessionManager
import `in`.saajhakhata.app.util.IstDate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object DemoDataSeeder {
    const val DEMO_TENANT_ID = "demo-tenant-123"
    const val DEMO_DEBTOR_ID_RAJESH = "demo-debtor-rajesh"

    suspend fun seedAndLoginAsDemo(
        db: SaajhaKhataDatabase,
        sessionManager: SessionManager,
        asVendor: Boolean = true
    ) {
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("Asia/Kolkata")
        }.format(Date())

        // 1. Seed Catalog Items
        val items = listOf(
            ItemEntity(
                id = "item-milk",
                tenantId = DEMO_TENANT_ID,
                sku = "milk",
                name = "फूल क्रीम दूध (Full Cream Milk)",
                unitCode = "L",
                stepMilli = 500L,
                defaultRatePaise = 6000L,
                isActive = true
            ),
            ItemEntity(
                id = "item-dahi",
                tenantId = DEMO_TENANT_ID,
                sku = "dahi",
                name = "ताज़ा दही (Fresh Dahi)",
                unitCode = "kg",
                stepMilli = 500L,
                defaultRatePaise = 8000L,
                isActive = true
            ),
            ItemEntity(
                id = "item-paneer",
                tenantId = DEMO_TENANT_ID,
                sku = "paneer",
                name = "मलाई पनीर (Malai Paneer)",
                unitCode = "g",
                stepMilli = 250L,
                defaultRatePaise = 36000L,
                isActive = true
            )
        )
        db.itemDao().upsertAll(items)

        // 2. Seed Route Debtors
        val debtors = listOf(
            DebtorEntity(
                id = DEMO_DEBTOR_ID_RAJESH,
                tenantId = DEMO_TENANT_ID,
                name = "राजेश शर्मा (फ्लैट 101)",
                phone = "8109705411",
                routeSeq = 1,
                balancePaise = 180000L,
                isActive = true
            ),
            DebtorEntity(
                id = "demo-debtor-sunita",
                tenantId = DEMO_TENANT_ID,
                name = "सुनीता वर्मा (फ्लैट 102)",
                phone = "9876543211",
                routeSeq = 2,
                balancePaise = 0L,
                isActive = true
            ),
            DebtorEntity(
                id = "demo-debtor-amit",
                tenantId = DEMO_TENANT_ID,
                name = "अमित पाटिल (फ्लैट 201)",
                phone = "9876543212",
                routeSeq = 3,
                balancePaise = 60000L,
                isActive = true
            ),
            DebtorEntity(
                id = "demo-debtor-priya",
                tenantId = DEMO_TENANT_ID,
                name = "प्रिया जोशी (फ्लैट 202)",
                phone = "9876543213",
                routeSeq = 4,
                balancePaise = 120000L,
                isActive = true
            )
        )
        db.debtorDao().upsertAll(debtors)

        // 3. Seed Today's Deliveries
        val entries = listOf(
            LedgerEntryEntity(
                id = "entry-rajesh-today",
                tenantId = DEMO_TENANT_ID,
                debtorId = DEMO_DEBTOR_ID_RAJESH,
                serviceDate = today,
                itemId = "item-milk",
                qtyMilli = 1500L,
                ratePaise = 6000L,
                amountPaise = 9000L,
                confirmState = LedgerEntryEntity.STATE_PENDING,
                syncStatus = LedgerEntryEntity.SYNC_STATUS_SYNCED
            ),
            LedgerEntryEntity(
                id = "entry-sunita-today",
                tenantId = DEMO_TENANT_ID,
                debtorId = "demo-debtor-sunita",
                serviceDate = today,
                itemId = "item-milk",
                qtyMilli = 2000L,
                ratePaise = 6000L,
                amountPaise = 12000L,
                confirmState = LedgerEntryEntity.STATE_CONFIRMED,
                syncStatus = LedgerEntryEntity.SYNC_STATUS_SYNCED
            ),
            LedgerEntryEntity(
                id = "entry-amit-prev",
                tenantId = DEMO_TENANT_ID,
                debtorId = "demo-debtor-amit",
                serviceDate = today,
                itemId = "item-milk",
                qtyMilli = 1000L,
                ratePaise = 6000L,
                amountPaise = 6000L,
                confirmState = LedgerEntryEntity.STATE_DISPUTED,
                syncStatus = LedgerEntryEntity.SYNC_STATUS_SYNCED
            )
        )
        db.ledgerEntryDao().upsertAll(entries)

        db.homePlanDao().upsertSkips(
            listOf(SkipEntity("demo-skip-sunita", DEMO_TENANT_ID, "demo-debtor-sunita", today, IstDate.today(plusDays = 3)))
        )
        db.homePlanDao().upsertIntents(
            listOf(
                IntentEntity(DEMO_TENANT_ID, "demo-debtor-amit", "item-milk", today, 2500L),
                IntentEntity(DEMO_TENANT_ID, DEMO_DEBTOR_ID_RAJESH, "item-milk", IstDate.today(plusDays = 1), 3000L)
            )
        )

        // 4. Save Dual-Role Session (Vendor + Household)
        val roles = listOf(
            RoleClaimDto(
                role = "OWNER",
                tenant_id = DEMO_TENANT_ID,
                debtor_id = null
            ),
            RoleClaimDto(
                role = "HOUSEHOLD",
                tenant_id = DEMO_TENANT_ID,
                debtor_id = DEMO_DEBTOR_ID_RAJESH
            )
        )

        sessionManager.saveTokens(
            accessToken = "demo-access-token",
            refreshToken = "demo-refresh-token",
            roles = roles
        )
        sessionManager.setActiveRoleAndTenant(
            role = if (asVendor) "OWNER" else "HOUSEHOLD",
            tenantId = DEMO_TENANT_ID,
            debtorId = if (asVendor) null else DEMO_DEBTOR_ID_RAJESH
        )
    }
}
