package `in`.saajhakhata.api.route

import `in`.saajhakhata.api.BaseApiTest
import `in`.saajhakhata.domain.id.UuidV7
import `in`.saajhakhata.persist.entity.DebtorEntity
import `in`.saajhakhata.persist.entity.DebtorItemEntity
import `in`.saajhakhata.persist.entity.IntentEntity
import `in`.saajhakhata.persist.entity.ItemEntity
import `in`.saajhakhata.persist.entity.LedgerEntryEntity
import `in`.saajhakhata.persist.entity.MembershipEntity
import `in`.saajhakhata.persist.entity.SkipWindowEntity
import `in`.saajhakhata.persist.entity.TenantEntity
import `in`.saajhakhata.security.jwt.JwtService
import `in`.saajhakhata.security.jwt.RoleClaim
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpHeaders
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Optional
import java.util.UUID

class RouteControllerTest : BaseApiTest() {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var jwtService: JwtService

    @Autowired
    private lateinit var routeService: RouteService

    private val tenantId = UuidV7.newId()
    private val ownerUserId = UuidV7.newId()
    private val helperUserId = UuidV7.newId()
    private val householdUserId = UuidV7.newId()
    private val debtorId1 = UuidV7.newId()
    private val debtorId2 = UuidV7.newId()
    private val primaryMembershipId1 = UuidV7.newId()
    private val primaryMembershipId2 = UuidV7.newId()
    private val milkItemId = UuidV7.newId()
    private val dahiItemId = UuidV7.newId()

    private lateinit var ownerToken: String
    private lateinit var helperToken: String
    private lateinit var householdToken: String

    private val istZone = ZoneId.of("Asia/Kolkata")
    private val todayIst = ZonedDateTime.now(istZone).toLocalDate()

    @BeforeEach
    fun setup() {
        ownerToken = jwtService.createAccessToken(
            userId = ownerUserId,
            phone = "+919876543210",
            roles = listOf(RoleClaim(tenant_id = tenantId.toString(), role = "OWNER"))
        )

        helperToken = jwtService.createAccessToken(
            userId = helperUserId,
            phone = "+919876543211",
            roles = listOf(RoleClaim(tenant_id = tenantId.toString(), role = "HELPER"))
        )

        householdToken = jwtService.createAccessToken(
            userId = householdUserId,
            phone = "+919876543212",
            roles = listOf(RoleClaim(tenant_id = tenantId.toString(), role = "HOUSEHOLD", debtor_id = debtorId1.toString()))
        )

        val tenant = TenantEntity(
            id = tenantId,
            name = "Morning Dairy",
            vertical = "milk",
            syncRev = 10L,
            createdAt = Instant.now(),
            updatedAt = Instant.now()
        )
        `when`(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tenant))

        val debtor1 = DebtorEntity(
            id = debtorId1,
            tenantId = tenantId,
            primaryMembershipId = primaryMembershipId1,
            name = "Sharma Ji (A-101)",
            routeSeq = 1,
            address = "Flat 101, Block A",
            createdAt = Instant.now(),
            updatedAt = Instant.now()
        )
        val debtor2 = DebtorEntity(
            id = debtorId2,
            tenantId = tenantId,
            primaryMembershipId = primaryMembershipId2,
            name = "Verma Ji (A-102)",
            routeSeq = 2,
            address = "Flat 102, Block A",
            createdAt = Instant.now(),
            updatedAt = Instant.now()
        )
        `when`(debtorRepository.findAllByTenantIdOrderByRouteSeqAscNameAsc(tenantId)).thenReturn(listOf(debtor1, debtor2))

        val mem1 = MembershipEntity(
            id = primaryMembershipId1,
            tenantId = tenantId,
            userId = null,
            phone = "+919876543212",
            role = "HOUSEHOLD",
            createdAt = Instant.now(),
            updatedAt = Instant.now()
        )
        val mem2 = MembershipEntity(
            id = primaryMembershipId2,
            tenantId = tenantId,
            userId = null,
            phone = "+919876543213",
            role = "HOUSEHOLD",
            createdAt = Instant.now(),
            updatedAt = Instant.now()
        )
        `when`(membershipRepository.findAllByTenantId(tenantId)).thenReturn(listOf(mem1, mem2))

        val milkItem = ItemEntity(
            id = milkItemId,
            tenantId = tenantId,
            sku = "milk",
            name = "Milk",
            unitCode = "L",
            stepMilli = 500,
            maxQtyMilli = 100000,
            alwaysOnRoute = true,
            defaultRatePaise = 6000,
            createdAt = Instant.now(),
            updatedAt = Instant.now()
        )
        val dahiItem = ItemEntity(
            id = dahiItemId,
            tenantId = tenantId,
            sku = "dahi",
            name = "Dahi",
            unitCode = "pcs",
            stepMilli = 1000,
            maxQtyMilli = 20000,
            alwaysOnRoute = false,
            defaultRatePaise = 4000,
            createdAt = Instant.now(),
            updatedAt = Instant.now()
        )
        `when`(itemRepository.findAllByTenantId(tenantId)).thenReturn(listOf(milkItem, dahiItem))

        val di1 = DebtorItemEntity(
            id = UuidV7.newId(),
            tenantId = tenantId,
            debtorId = debtorId1,
            itemId = milkItemId,
            defaultQtyMilli = 1500, // 1.5 L
            ratePaise = 6000,
            createdAt = Instant.now(),
            updatedAt = Instant.now()
        )
        `when`(debtorItemRepository.findAllByTenantId(tenantId)).thenReturn(listOf(di1))

        // Invalidate any cache from previous runs
        routeService.invalidateRouteCache(tenantId, todayIst)
    }

    @Test
    fun `get route succeeds for owner and returns stops with defaults`() {
        mockMvc.perform(
            get("/v1/route/$todayIst")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
        )
            .andExpect(status().isOk)
            .andExpect(header().exists(HttpHeaders.ETAG))
            .andExpect(jsonPath("$.service_date").value(todayIst.toString()))
            .andExpect(jsonPath("$.total_doors").value(2))
            .andExpect(jsonPath("$.stops[0].debtor_id").value(debtorId1.toString()))
            .andExpect(jsonPath("$.stops[0].name").value("Sharma Ji (A-101)"))
            .andExpect(jsonPath("$.stops[0].phone").value("+919876543212"))
            .andExpect(jsonPath("$.stops[0].items[0].sku").value("milk"))
            .andExpect(jsonPath("$.stops[0].items[0].suggested_qty_milli").value(1500))
            .andExpect(jsonPath("$.stops[0].items[0].flag").value("DEFAULT"))
            .andExpect(jsonPath("$.stops[1].debtor_id").value(debtorId2.toString()))
            .andExpect(jsonPath("$.stops[1].items[0].suggested_qty_milli").value(0))
    }

    @Test
    fun `get route succeeds for helper`() {
        mockMvc.perform(
            get("/v1/route/$todayIst")
                .header("Authorization", "Bearer $helperToken")
                .header("X-Tenant-Id", tenantId.toString())
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.total_doors").value(2))
    }

    @Test
    fun `get route returns 403 forbidden for household`() {
        mockMvc.perform(
            get("/v1/route/$todayIst")
                .header("Authorization", "Bearer $householdToken")
                .header("X-Tenant-Id", tenantId.toString())
        )
            .andExpect(status().isForbidden)
    }

    @Test
    fun `get route with matching If-None-Match returns 304 not modified`() {
        val result = mockMvc.perform(
            get("/v1/route/$todayIst")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
        )
            .andExpect(status().isOk)
            .andReturn()

        val etag = result.response.getHeader(HttpHeaders.ETAG)

        mockMvc.perform(
            get("/v1/route/$todayIst")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
                .header(HttpHeaders.IF_NONE_MATCH, etag!!)
        )
            .andExpect(status().isNotModified)
    }

    @Test
    fun `get route reflects active skip window for debtor`() {
        val skip = SkipWindowEntity(
            id = UuidV7.newId(),
            tenantId = tenantId,
            debtorId = debtorId1,
            fromDate = todayIst.minusDays(1),
            toDate = todayIst.plusDays(2),
            note = "Going out of town",
            createdBy = ownerUserId,
            createdAt = Instant.now(),
            updatedAt = Instant.now()
        )
        `when`(skipWindowRepository.findAllActiveSkipsForDate(tenantId, todayIst)).thenReturn(listOf(skip))
        routeService.invalidateRouteCache(tenantId, todayIst)

        mockMvc.perform(
            get("/v1/route/$todayIst")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.stops[0].is_skipped").value(true))
            .andExpect(jsonPath("$.stops[0].skip_note").value("Going out of town"))
            .andExpect(jsonPath("$.stops[0].items[0].flag").value("SKIP"))
            .andExpect(jsonPath("$.stops[0].items[0].suggested_qty_milli").value(0))
            .andExpect(jsonPath("$.skip_doors").value(1))
    }

    @Test
    fun `get route reflects intent override over standing default`() {
        val intent = IntentEntity(
            id = UuidV7.newId(),
            tenantId = tenantId,
            debtorId = debtorId1,
            itemId = milkItemId,
            serviceDate = todayIst,
            qtyMilli = 2000, // Wants 2.0L instead of 1.5L
            source = "WHATSAPP",
            createdAt = Instant.now(),
            updatedAt = Instant.now()
        )
        `when`(intentRepository.findAllByTenantIdAndServiceDate(tenantId, todayIst)).thenReturn(listOf(intent))
        routeService.invalidateRouteCache(tenantId, todayIst)

        mockMvc.perform(
            get("/v1/route/$todayIst")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.stops[0].items[0].flag").value("INTENT"))
            .andExpect(jsonPath("$.stops[0].items[0].suggested_qty_milli").value(2000))
    }

    @Test
    fun `get route shows recorded actual entry if already marked`() {
        val entry = LedgerEntryEntity(
            id = UuidV7.newId(),
            tenantId = tenantId,
            debtorId = debtorId1,
            itemId = milkItemId,
            serviceDate = todayIst,
            qtyMilli = 1500,
            ratePaise = 6000,
            amountPaise = 9000,
            confirmState = "PENDING_CONFIRM",
            autoConfirmAt = Instant.now().plusSeconds(86400),
            disputeUntil = Instant.now().plusSeconds(86400 * 7),
            recorderUserId = ownerUserId,
            recorderRole = "OWNER",
            clientUuid = UuidV7.newId(),
            createdAt = Instant.now(),
            updatedAt = Instant.now()
        )
        `when`(ledgerEntryRepository.findLiveByTenantAndDate(tenantId, todayIst)).thenReturn(listOf(entry))
        routeService.invalidateRouteCache(tenantId, todayIst)

        mockMvc.perform(
            get("/v1/route/$todayIst")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.recorded_doors").value(1))
            .andExpect(jsonPath("$.stops[0].items[0].actual_entry_id").value(entry.id.toString()))
            .andExpect(jsonPath("$.stops[0].items[0].actual_qty_milli").value(1500))
            .andExpect(jsonPath("$.stops[0].items[0].actual_amount_paise").value(9000))
            .andExpect(jsonPath("$.stops[0].items[0].confirm_state").value("PENDING_CONFIRM"))
    }
}
