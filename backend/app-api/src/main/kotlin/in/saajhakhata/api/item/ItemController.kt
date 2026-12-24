package `in`.saajhakhata.api.item

import com.fasterxml.jackson.databind.ObjectMapper
import `in`.saajhakhata.api.sync.ItemSnapshotDto
import `in`.saajhakhata.domain.id.UuidV7
import `in`.saajhakhata.persist.entity.ItemEntity
import `in`.saajhakhata.persist.repository.ItemRepository
import `in`.saajhakhata.persist.repository.SyncEventRepository
import `in`.saajhakhata.persist.repository.TenantRepository
import `in`.saajhakhata.security.guard.RoleGuard
import `in`.saajhakhata.security.tenant.TenantContextHolder
import jakarta.validation.Valid
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import java.time.Instant
import java.util.UUID
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

data class ItemResponse(
    val id: UUID,
    val tenant_id: UUID,
    val sku: String,
    val name: String,
    val unit_code: String,
    val step_milli: Long,
    val max_qty_milli: Long,
    val always_on_route: Boolean,
    val aliases: List<String>,
    val qty_precision: Int,
    val default_rate_paise: Long
)

data class CreateItemRequest(
    @field:NotBlank(message = "sku is required")
    val sku: String,
    @field:NotBlank(message = "name is required")
    val name: String,
    @field:NotBlank(message = "unit_code is required")
    val unit_code: String,
    @field:Min(value = 1, message = "step_milli must be > 0")
    val step_milli: Long,
    val max_qty_milli: Long = 1_000_000_000L,
    val always_on_route: Boolean = false,
    val aliases: List<String> = emptyList(),
    val qty_precision: Int = 0,
    @field:Min(value = 1, message = "default_rate_paise must be > 0")
    val default_rate_paise: Long
)

data class UpdateItemRequest(
    @field:NotBlank(message = "name is required")
    val name: String,
    @field:Min(value = 1, message = "step_milli must be > 0")
    val step_milli: Long,
    val max_qty_milli: Long = 1_000_000_000L,
    val always_on_route: Boolean = false,
    val aliases: List<String> = emptyList(),
    val qty_precision: Int = 0,
    @field:Min(value = 1, message = "default_rate_paise must be > 0")
    val default_rate_paise: Long
)

@RestController
@RequestMapping("/v1/items")
class ItemController(
    private val itemRepository: ItemRepository,
    private val roleGuard: RoleGuard,
    private val tenantRepository: TenantRepository,
    private val syncEventRepository: SyncEventRepository,
    private val objectMapper: ObjectMapper
) {

    @GetMapping
    fun listItems(): ResponseEntity<List<ItemResponse>> {
        val ctx = TenantContextHolder.require()
        val items = itemRepository.findAllByTenantId(ctx.tenantId)
        return ResponseEntity.ok(items.map { it.toResponse() })
    }

    @PostMapping
    fun createItem(@Valid @RequestBody req: CreateItemRequest): ResponseEntity<Any> {
        roleGuard.requireOwner()
        val ctx = TenantContextHolder.require()

        val normalizedSku = req.sku.trim().lowercase()
        val existing = itemRepository.findByTenantIdAndSku(ctx.tenantId, normalizedSku)
        if (existing != null) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(
                mapOf("error" to "DUPLICATE_SKU", "message" to "Item with SKU '$normalizedSku' already exists")
            )
        }

        val now = Instant.now()
        val itemId = UuidV7.newId()
        val aliasList = req.aliases.map { it.trim() }.filter { it.isNotBlank() }
        itemRepository.insert(
            id = itemId,
            tenantId = ctx.tenantId,
            sku = normalizedSku,
            name = req.name.trim(),
            unitCode = req.unit_code.trim(),
            stepMilli = req.step_milli,
            maxQtyMilli = req.max_qty_milli,
            alwaysOnRoute = req.always_on_route,
            aliases = aliasList.toTypedArray(),
            qtyPrecision = req.qty_precision,
            defaultRatePaise = req.default_rate_paise,
            createdAt = now,
            updatedAt = now
        )
        val saved = itemRepository.findByTenantIdAndId(ctx.tenantId, itemId)
            ?: ItemEntity(
                id = itemId,
                tenantId = ctx.tenantId,
                sku = normalizedSku,
                name = req.name.trim(),
                unitCode = req.unit_code.trim(),
                stepMilli = req.step_milli,
                maxQtyMilli = req.max_qty_milli,
                alwaysOnRoute = req.always_on_route,
                aliases = aliasList,
                qtyPrecision = req.qty_precision,
                defaultRatePaise = req.default_rate_paise,
                createdAt = now,
                updatedAt = now
            )
        tellPhones(saved)
        return ResponseEntity.status(HttpStatus.CREATED).body(saved.toResponse())
    }

    @PutMapping("/{id}")
    fun updateItem(
        @PathVariable id: UUID,
        @Valid @RequestBody req: UpdateItemRequest
    ): ResponseEntity<ItemResponse> {
        roleGuard.requireOwner()
        val ctx = TenantContextHolder.require()

        val existing = itemRepository.findByTenantIdAndId(ctx.tenantId, id)
            ?: return ResponseEntity.notFound().build()

        val now = Instant.now()
        val updated = existing.copy(
            name = req.name.trim(),
            stepMilli = req.step_milli,
            maxQtyMilli = req.max_qty_milli,
            alwaysOnRoute = req.always_on_route,
            aliases = req.aliases.map { it.trim() }.filter { it.isNotBlank() },
            qtyPrecision = req.qty_precision,
            defaultRatePaise = req.default_rate_paise,
            updatedAt = now
        )
        val saved = itemRepository.save(updated)
        tellPhones(saved)
        return ResponseEntity.ok(saved.toResponse())
    }

    /** Every phone of the dairy keeps its own copy of the products and prices. */
    private fun tellPhones(item: ItemEntity) {
        val payload = ItemSnapshotDto(
            id = item.id,
            sku = item.sku,
            name = item.name,
            unit_code = item.unitCode,
            step_milli = item.stepMilli,
            max_qty_milli = item.maxQtyMilli,
            default_rate_paise = item.defaultRatePaise
        )
        syncEventRepository.insertSyncEvent(
            tenantId = item.tenantId,
            rev = tenantRepository.incrementSyncRev(item.tenantId),
            debtorId = null,
            visibility = "TENANT",
            op = "UPSERT_ITEM",
            rowPk = item.id,
            payload = objectMapper.writeValueAsString(payload),
            createdAt = item.updatedAt
        )
    }

    private fun ItemEntity.toResponse() = ItemResponse(
        id = id,
        tenant_id = tenantId,
        sku = sku,
        name = name,
        unit_code = unitCode,
        step_milli = stepMilli,
        max_qty_milli = maxQtyMilli,
        always_on_route = alwaysOnRoute,
        aliases = aliases,
        qty_precision = qtyPrecision,
        default_rate_paise = defaultRatePaise
    )
}
