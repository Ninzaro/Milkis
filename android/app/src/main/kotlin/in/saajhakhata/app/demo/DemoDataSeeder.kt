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

object DemoDataSeeder {
    const val DEMO_TENANT_ID = "demo-tenant-123"
    const val DEMO_DEBTOR_ID_RAJESH = "demo-debtor-rajesh"

    suspend fun seedAndLoginAsDemo(
        db: SaajhaKhataDatabase,
        sessionManager: SessionManager,
        asVendor: Boolean = true
    ) {
        val today = IstDate.today()

        // 1. Seed Catalog Items
        val items = listOf(
            ItemEntity(
                id = "item-milk",
                tenantId = DEMO_TENANT_ID,
                sku = "milk",
                name = "दूध (Milk)",
                unitCode = "L",
                stepMilli = 500L,
                defaultRatePaise = 6000L,
                isActive = true
            ),
            ItemEntity(
                id = "item-dahi",
                tenantId = DEMO_TENANT_ID,
                sku = "dahi",
                name = "दही (Curd)",
                unitCode = "kg",
                stepMilli = 500L,
                defaultRatePaise = 8000L,
                isActive = true
            ),
            ItemEntity(
                id = "item-paneer",
                tenantId = DEMO_TENANT_ID,
                sku = "paneer",
                name = "पनीर (Paneer)",
                unitCode = "kg",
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
                name = "राजेश शर्मा",
                phone = "9876543210",
                routeSeq = 1,
                balancePaise = 180000L,
                isActive = true
            ),
            DebtorEntity(
                id = "demo-debtor-sunita",
                tenantId = DEMO_TENANT_ID,
                name = "सुनीता वर्मा",
                phone = "9876543211",
                routeSeq = 2,
                balancePaise = 0L,
                isActive = true
            ),
            DebtorEntity(
                id = "demo-debtor-amit",
                tenantId = DEMO_TENANT_ID,
                name = "अमित पाटिल",
                phone = "9876543212",
                routeSeq = 3,
                balancePaise = 60000L,
                isActive = true
            ),
            DebtorEntity(
                id = "demo-debtor-priya",
                tenantId = DEMO_TENANT_ID,
                name = "प्रिया जोशी",
                phone = "9876543213",
                routeSeq = 4,
                balancePaise = 120000L,
                isActive = true
            )
        )
        db.debtorDao().upsertAll(debtors)

        // 3. The last ten days, so the round knows what each home usually takes
        fun milk(debtorId: String, daysAgo: Int, qtyMilli: Long, state: String) = LedgerEntryEntity(
            id = "$debtorId-$daysAgo",
            tenantId = DEMO_TENANT_ID,
            debtorId = debtorId,
            serviceDate = IstDate.today(plusDays = -daysAgo),
            itemId = "item-milk",
            qtyMilli = qtyMilli,
            ratePaise = 6000L,
            amountPaise = qtyMilli * 6000L / 1000,
            confirmState = state,
            syncStatus = LedgerEntryEntity.SYNC_STATUS_SYNCED
        )
        val usual = mapOf(
            DEMO_DEBTOR_ID_RAJESH to 1500L,
            "demo-debtor-sunita" to 2000L,
            "demo-debtor-amit" to 1000L,
            "demo-debtor-priya" to 500L
        )
        val entries = usual.flatMap { (debtorId, qtyMilli) ->
            (2..10).map { milk(debtorId, it, qtyMilli, LedgerEntryEntity.STATE_CONFIRMED) }
        } + listOf(
            milk("demo-debtor-amit", 1, 2000L, LedgerEntryEntity.STATE_DISPUTED),
            milk("demo-debtor-priya", 1, 500L, LedgerEntryEntity.STATE_PENDING),
            milk(DEMO_DEBTOR_ID_RAJESH, 0, 1500L, LedgerEntryEntity.STATE_PENDING)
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
