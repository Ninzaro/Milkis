package `in`.saajhakhata.api.item

import `in`.saajhakhata.api.BaseApiTest
import `in`.saajhakhata.domain.id.UuidV7
import `in`.saajhakhata.persist.entity.ItemEntity
import `in`.saajhakhata.security.jwt.JwtService
import `in`.saajhakhata.security.jwt.RoleClaim
import java.time.Instant
import java.util.UUID
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

class ItemControllerTest : BaseApiTest() {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var jwtService: JwtService

    private val tenantId = UuidV7.newId()
    private val ownerUserId = UuidV7.newId()
    private val helperUserId = UuidV7.newId()
    private val householdUserId = UuidV7.newId()
    private val debtorId = UuidV7.newId()

    private lateinit var ownerToken: String
    private lateinit var helperToken: String
    private lateinit var householdToken: String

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
            roles = listOf(RoleClaim(tenant_id = tenantId.toString(), role = "HOUSEHOLD", debtor_id = debtorId.toString()))
        )

        `when`(itemRepository.save(org.mockito.ArgumentMatchers.any(ItemEntity::class.java)))
            .thenAnswer { it.arguments[0] as ItemEntity }
    }

    @Test
    fun `listItems returns catalog items for tenant`() {
        val now = Instant.now()
        val milkItem = ItemEntity(
            id = UuidV7.newId(),
            tenantId = tenantId,
            sku = "milk",
            name = "दूध (Milk)",
            unitCode = "L",
            stepMilli = 500L,
            maxQtyMilli = 100000L,
            alwaysOnRoute = true,
            aliases = listOf("दूध", "doodh", "milk"),
            qtyPrecision = 1,
            defaultRatePaise = 6000L,
            createdAt = now,
            updatedAt = now
        )

        `when`(itemRepository.findAllByTenantId(tenantId)).thenReturn(listOf(milkItem))

        mockMvc.perform(
            get("/v1/items")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$[0].sku").value("milk"))
            .andExpect(jsonPath("$[0].unit_code").value("L"))
            .andExpect(jsonPath("$[0].step_milli").value(500))
            .andExpect(jsonPath("$[0].always_on_route").value(true))
            .andExpect(jsonPath("$[0].aliases[0]").value("दूध"))
            .andExpect(jsonPath("$[0].default_rate_paise").value(6000))
    }

    @Test
    fun `owner can create new item in catalog`() {
        `when`(itemRepository.findByTenantIdAndSku(tenantId, "butter")).thenReturn(null)

        val requestBody = """
            {
                "sku": "butter",
                "name": "मक्खन (Butter)",
                "unit_code": "g",
                "step_milli": 100000,
                "max_qty_milli": 2000000,
                "always_on_route": false,
                "aliases": ["मक्खन", "butter"],
                "qty_precision": 0,
                "default_rate_paise": 5500
            }
        """.trimIndent()

        mockMvc.perform(
            post("/v1/items")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(requestBody)
        ).andExpect(status().isCreated)
            .andExpect(jsonPath("$.sku").value("butter"))
            .andExpect(jsonPath("$.name").value("मक्खन (Butter)"))
            .andExpect(jsonPath("$.step_milli").value(100000))
            .andExpect(jsonPath("$.default_rate_paise").value(5500))
    }

    @Test
    fun `creating item with duplicate sku returns 409 DUPLICATE_SKU`() {
        val now = Instant.now()
        val existing = ItemEntity(
            id = UuidV7.newId(),
            tenantId = tenantId,
            sku = "milk",
            name = "Milk",
            unitCode = "L",
            stepMilli = 500L,
            defaultRatePaise = 6000L,
            createdAt = now,
            updatedAt = now
        )
        `when`(itemRepository.findByTenantIdAndSku(tenantId, "milk")).thenReturn(existing)

        val requestBody = """
            {
                "sku": "milk",
                "name": "Duplicate Milk",
                "unit_code": "L",
                "step_milli": 500,
                "default_rate_paise": 6000
            }
        """.trimIndent()

        mockMvc.perform(
            post("/v1/items")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(requestBody)
        ).andExpect(status().isConflict)
            .andExpect(jsonPath("$.error").value("DUPLICATE_SKU"))
    }

    @Test
    fun `helper and household cannot create item`() {
        val requestBody = """
            {
                "sku": "ghee",
                "name": "Ghee",
                "unit_code": "kg",
                "step_milli": 1000,
                "default_rate_paise": 70000
            }
        """.trimIndent()

        mockMvc.perform(
            post("/v1/items")
                .header("Authorization", "Bearer $helperToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(requestBody)
        ).andExpect(status().isForbidden)

        mockMvc.perform(
            post("/v1/items")
                .header("Authorization", "Bearer $householdToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(requestBody)
        ).andExpect(status().isForbidden)
    }

    @Test
    fun `owner can update item in catalog`() {
        val itemId = UuidV7.newId()
        val now = Instant.now()
        val existing = ItemEntity(
            id = itemId,
            tenantId = tenantId,
            sku = "milk",
            name = "Old Milk",
            unitCode = "L",
            stepMilli = 500L,
            defaultRatePaise = 5500L,
            createdAt = now,
            updatedAt = now
        )
        `when`(itemRepository.findByTenantIdAndId(tenantId, itemId)).thenReturn(existing)

        val requestBody = """
            {
                "name": "Fresh Cow Milk",
                "step_milli": 500,
                "max_qty_milli": 100000,
                "always_on_route": true,
                "aliases": ["fresh milk"],
                "qty_precision": 1,
                "default_rate_paise": 6200
            }
        """.trimIndent()

        mockMvc.perform(
            put("/v1/items/$itemId")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(requestBody)
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.name").value("Fresh Cow Milk"))
            .andExpect(jsonPath("$.default_rate_paise").value(6200))
    }
}
