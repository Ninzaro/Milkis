package `in`.saajhakhata.api.debtor

import `in`.saajhakhata.domain.id.UuidV7
import `in`.saajhakhata.persist.entity.AuditEventEntity
import `in`.saajhakhata.persist.entity.DebtorEntity
import `in`.saajhakhata.persist.entity.DebtorItemEntity
import `in`.saajhakhata.persist.entity.MembershipEntity
import `in`.saajhakhata.persist.repository.AuditEventRepository
import `in`.saajhakhata.persist.repository.DebtorItemRepository
import `in`.saajhakhata.persist.repository.DebtorRepository
import `in`.saajhakhata.persist.repository.ItemRepository
import `in`.saajhakhata.persist.repository.LedgerEntryRepository
import `in`.saajhakhata.persist.repository.MembershipRepository
import `in`.saajhakhata.security.guard.PlanGuard
import `in`.saajhakhata.security.guard.RoleGuard
import `in`.saajhakhata.security.phone.PhoneUtils
import `in`.saajhakhata.security.tenant.TenantContextHolder
import jakarta.validation.Valid
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

data class CreateDebtorRequest(
    @field:NotBlank(message = "name is required")
    val name: String,
    @field:NotBlank(message = "phone is required")
    val phone: String,
    val route_seq: Int = 0,
    val address: String? = null,
    val notes: String? = null
)

data class DebtorResponse(
    val id: UUID,
    val tenant_id: UUID,
    val name: String,
    val route_seq: Int,
    val phone: String? = null,
    val address: String? = null,
    val notes: String? = null
)

data class ContactInput(
    val name: String,
    val phones: List<String> = emptyList()
)

data class ImportContactsRequest(
    val contacts: List<ContactInput> = emptyList()
)

data class ImportContactsResponse(
    val imported_count: Int,
    val skipped_count: Int
)

data class UpdateRouteSeqRequest(
    @field:Min(value = 0, message = "route_seq must be >= 0")
    val route_seq: Int
)

data class DebtorItemRequest(
    @field:Min(value = 1, message = "rate_paise must be > 0")
    val rate_paise: Long,
    @field:Min(value = 0, message = "default_qty_milli must be >= 0")
    val default_qty_milli: Long = 0
)

data class DebtorItemResponse(
    val id: UUID,
    val tenant_id: UUID,
    val debtor_id: UUID,
    val item_id: UUID,
    val default_qty_milli: Long,
    val rate_paise: Long
)

data class CollectResponse(
    val debtor_id: UUID,
    val amount_paise: Long,
    val status: String
)

@RestController
@RequestMapping("/v1/debtors")
class DebtorController(
    private val debtorRepository: DebtorRepository,
    private val membershipRepository: MembershipRepository,
    private val debtorItemRepository: DebtorItemRepository,
    private val itemRepository: ItemRepository,
    private val ledgerEntryRepository: LedgerEntryRepository,
    private val auditEventRepository: AuditEventRepository,
    private val roleGuard: RoleGuard,
    private val planGuard: PlanGuard
) {

    @GetMapping
    fun listDebtors(): ResponseEntity<List<DebtorResponse>> {
        // Only vendors (Owner/Helper) can list the directory of debtors (§7, §24)
        roleGuard.requireVendor()
        val ctx = TenantContextHolder.require()

        val debtors = debtorRepository.findAllByTenantIdOrderByRouteSeqAscNameAsc(ctx.tenantId)
        val membershipsById = membershipRepository.findAllByTenantId(ctx.tenantId).associateBy { it.id }

        return ResponseEntity.ok(
            debtors.map { d ->
                DebtorResponse(
                    id = d.id,
                    tenant_id = d.tenantId,
                    name = d.name,
                    route_seq = d.routeSeq,
                    phone = membershipsById[d.primaryMembershipId]?.phone,
                    address = d.address,
                    notes = d.notes
                )
            }
        )
    }

    @PostMapping
    @Transactional
    fun createDebtor(@Valid @RequestBody req: CreateDebtorRequest): ResponseEntity<DebtorResponse> {
        // Only OWNER can add a debtor (§7)
        roleGuard.requireOwner()
        val ctx = TenantContextHolder.require()

        // Enforce plan limits and active subscription (§15)
        planGuard.checkCanAddHousehold(ctx.tenantId)
        planGuard.checkMutationAllowed(ctx.tenantId, ctx.role)

        val normalizedPhone = PhoneUtils.normalizeInE164(req.phone)
            ?: return ResponseEntity.badRequest().build()

        val now = Instant.now()

        // 1. Create or link primary membership (Invariant §6: debtor has NO phone column)
        val membership = membershipRepository.findByTenantIdAndPhoneAndRole(ctx.tenantId, normalizedPhone, "HOUSEHOLD")
            ?: run {
                val memId = UuidV7.newId()
                membershipRepository.insert(
                    id = memId,
                    tenantId = ctx.tenantId,
                    userId = null, // linked when household logs in
                    phone = normalizedPhone,
                    role = "HOUSEHOLD",
                    status = "ACTIVE",
                    createdAt = now,
                    updatedAt = now
                )
                MembershipEntity(
                    id = memId,
                    tenantId = ctx.tenantId,
                    userId = null,
                    phone = normalizedPhone,
                    role = "HOUSEHOLD",
                    status = "ACTIVE",
                    createdAt = now,
                    updatedAt = now
                )
            }

        // 2. Create debtor
        val debtorId = UuidV7.newId()
        debtorRepository.insert(
            id = debtorId,
            tenantId = ctx.tenantId,
            primaryMembershipId = membership.id,
            name = req.name.trim(),
            routeSeq = req.route_seq,
            address = req.address?.trim(),
            notes = req.notes?.trim(),
            createdAt = now,
            updatedAt = now
        )

        return ResponseEntity.status(HttpStatus.CREATED).body(
            DebtorResponse(
                id = debtorId,
                tenant_id = ctx.tenantId,
                name = req.name.trim(),
                route_seq = req.route_seq,
                phone = membership.phone,
                address = req.address?.trim(),
                notes = req.notes?.trim()
            )
        )
    }

    @DeleteMapping("/{id}")
    @Transactional
    fun deleteDebtor(@PathVariable id: UUID): ResponseEntity<Void> {
        roleGuard.requireOwner()
        val ctx = TenantContextHolder.require()
        val debtor = debtorRepository.findByTenantIdAndId(ctx.tenantId, id)
            ?: return ResponseEntity.notFound().build()
        debtorRepository.deleteById(id)
        return ResponseEntity.noContent().build()
    }

    @PostMapping("/import-contacts")
    @Transactional
    fun importContacts(@RequestBody req: ImportContactsRequest): ResponseEntity<ImportContactsResponse> {
        roleGuard.requireOwner()
        val ctx = TenantContextHolder.require()
        planGuard.checkMutationAllowed(ctx.tenantId, ctx.role)

        // 1. Filter candidates with valid E.164 phones
        data class ValidContact(val name: String, val phone: String)
        val validCandidates = mutableListOf<ValidContact>()

        for (c in req.contacts) {
            val trimmedName = c.name.trim()
            if (trimmedName.isBlank()) continue

            for (rawPhone in c.phones) {
                val normalized = PhoneUtils.normalizeInE164(rawPhone)
                if (normalized != null) {
                    validCandidates.add(ValidContact(trimmedName, normalized))
                    break // pick first valid phone for this contact
                }
            }
        }

        // Dedupe candidates against each other by phone
        val distinctCandidates = validCandidates.distinctBy { it.phone }

        // 2. Query existing household memberships in tenant to deduplicate
        val candidatePhones = distinctCandidates.map { it.phone }
        val existingMemberships = if (candidatePhones.isNotEmpty()) {
            membershipRepository.findAllByTenantIdAndPhoneIn(ctx.tenantId, candidatePhones)
                .associateBy { it.phone }
        } else {
            emptyMap()
        }

        // Filter out contacts that already exist as debtors in this tenant
        val toImport = distinctCandidates.filter { contact ->
            val existing = existingMemberships[contact.phone]
            if (existing == null) {
                true
            } else {
                // If membership exists, check if already linked to a debtor
                debtorRepository.findByTenantIdAndPrimaryMembershipId(ctx.tenantId, existing.id) == null
            }
        }

        val skippedCount = req.contacts.size - toImport.size

        // 3. Enforce plan limit for batch addition
        planGuard.checkCanAddHouseholds(ctx.tenantId, toImport.size)

        // 4. Create memberships and debtors
        val now = Instant.now()
        var currentRouteSeq = debtorRepository.findMaxRouteSeqByTenantId(ctx.tenantId)

        for (contact in toImport) {
            val membership = existingMemberships[contact.phone] ?: run {
                val memId = UuidV7.newId()
                membershipRepository.insert(
                    id = memId,
                    tenantId = ctx.tenantId,
                    userId = null,
                    phone = contact.phone,
                    role = "HOUSEHOLD",
                    status = "ACTIVE",
                    createdAt = now,
                    updatedAt = now
                )
                MembershipEntity(
                    id = memId,
                    tenantId = ctx.tenantId,
                    userId = null,
                    phone = contact.phone,
                    role = "HOUSEHOLD",
                    status = "ACTIVE",
                    createdAt = now,
                    updatedAt = now
                )
            }

            currentRouteSeq++
            val debtorId = UuidV7.newId()
            debtorRepository.insert(
                id = debtorId,
                tenantId = ctx.tenantId,
                primaryMembershipId = membership.id,
                name = contact.name,
                routeSeq = currentRouteSeq,
                address = null,
                notes = null,
                createdAt = now,
                updatedAt = now
            )
        }

        // 5. Audit log: record COUNT ONLY, never phone numbers in logs (§17)
        val auditId = UuidV7.newId()
        auditEventRepository.insert(
            id = auditId,
            tenantId = ctx.tenantId,
            actorUserId = ctx.user.userId,
            actorRole = "OWNER",
            action = "CONTACTS_IMPORT",
            entityType = "DEBTOR",
            entityId = ctx.tenantId,
            details = """{"imported_count":${toImport.size},"skipped_count":$skippedCount}""",
            createdAt = now
        )

        return ResponseEntity.ok(
            ImportContactsResponse(
                imported_count = toImport.size,
                skipped_count = skippedCount
            )
        )
    }

    @PatchMapping("/{id}/route-seq")
    fun updateRouteSeq(
        @PathVariable id: UUID,
        @Valid @RequestBody req: UpdateRouteSeqRequest
    ): ResponseEntity<DebtorResponse> {
        roleGuard.requireOwner()
        val ctx = TenantContextHolder.require()

        val debtor = debtorRepository.findByTenantIdAndId(ctx.tenantId, id)
            ?: return ResponseEntity.notFound().build()

        val updated = debtor.copy(routeSeq = req.route_seq, updatedAt = Instant.now())
        val saved = debtorRepository.save(updated)
        val membership = membershipRepository.findById(saved.primaryMembershipId).orElse(null)

        return ResponseEntity.ok(
            DebtorResponse(
                id = saved.id,
                tenant_id = saved.tenantId,
                name = saved.name,
                route_seq = saved.routeSeq,
                phone = membership?.phone,
                address = saved.address,
                notes = saved.notes
            )
        )
    }

    @PutMapping("/{id}/items/{itemId}")
    fun setDebtorItem(
        @PathVariable id: UUID,
        @PathVariable itemId: UUID,
        @Valid @RequestBody req: DebtorItemRequest
    ): ResponseEntity<DebtorItemResponse> {
        roleGuard.requireOwner()
        val ctx = TenantContextHolder.require()

        debtorRepository.findByTenantIdAndId(ctx.tenantId, id)
            ?: return ResponseEntity.notFound().build()
        itemRepository.findByTenantIdAndId(ctx.tenantId, itemId)
            ?: return ResponseEntity.notFound().build()

        val now = Instant.now()
        val existing = debtorItemRepository.findByTenantIdAndDebtorIdAndItemId(ctx.tenantId, id, itemId)
        val entity = if (existing != null) {
            existing.copy(
                defaultQtyMilli = req.default_qty_milli,
                ratePaise = req.rate_paise,
                updatedAt = now
            )
        } else {
            DebtorItemEntity(
                id = UuidV7.newId(),
                tenantId = ctx.tenantId,
                debtorId = id,
                itemId = itemId,
                defaultQtyMilli = req.default_qty_milli,
                ratePaise = req.rate_paise,
                createdAt = now,
                updatedAt = now
            )
        }
        val saved = debtorItemRepository.save(entity)
        return ResponseEntity.ok(
            DebtorItemResponse(
                id = saved.id,
                tenant_id = saved.tenantId,
                debtor_id = saved.debtorId,
                item_id = saved.itemId,
                default_qty_milli = saved.defaultQtyMilli,
                rate_paise = saved.ratePaise
            )
        )
    }

    @GetMapping("/{id}/items")
    fun listDebtorItems(@PathVariable id: UUID): ResponseEntity<List<DebtorItemResponse>> {
        val ctx = TenantContextHolder.require()
        if (ctx.role == "HOUSEHOLD") {
            roleGuard.requireHousehold(id)
        }

        debtorRepository.findByTenantIdAndId(ctx.tenantId, id)
            ?: return ResponseEntity.notFound().build()

        val items = debtorItemRepository.findAllByTenantIdAndDebtorId(ctx.tenantId, id)
        return ResponseEntity.ok(
            items.map {
                DebtorItemResponse(
                    id = it.id,
                    tenant_id = it.tenantId,
                    debtor_id = it.debtorId,
                    item_id = it.itemId,
                    default_qty_milli = it.defaultQtyMilli,
                    rate_paise = it.ratePaise
                )
            }
        )
    }

    @GetMapping("/{id}")
    fun getDebtor(@PathVariable id: UUID): ResponseEntity<DebtorResponse> {
        val ctx = TenantContextHolder.require()

        // If caller is HOUSEHOLD, strictly verify debtor ownership (§24)
        if (ctx.role == "HOUSEHOLD") {
            roleGuard.requireHousehold(id)
        }

        val debtor = debtorRepository.findByTenantIdAndId(ctx.tenantId, id)
            ?: return ResponseEntity.notFound().build()
        val membership = membershipRepository.findById(debtor.primaryMembershipId).orElse(null)

        return ResponseEntity.ok(
            DebtorResponse(
                id = debtor.id,
                tenant_id = debtor.tenantId,
                name = debtor.name,
                route_seq = debtor.routeSeq,
                phone = membership?.phone,
                address = debtor.address,
                notes = debtor.notes
            )
        )
    }

    @PostMapping("/{id}/collect")
    fun createCollectLink(@PathVariable id: UUID): ResponseEntity<CollectResponse> {
        // Only OWNER can create UPI collect links (§7, §24)
        roleGuard.requireOwner()
        val ctx = TenantContextHolder.require()
        planGuard.checkMutationAllowed(ctx.tenantId, ctx.role)

        val debtor = debtorRepository.findByTenantIdAndId(ctx.tenantId, id)
            ?: return ResponseEntity.notFound().build()

        return ResponseEntity.ok(
            CollectResponse(debtor_id = debtor.id, amount_paise = 10000, status = "LINK_OPEN")
        )
    }

    @PostMapping("/{id}/confirm")
    fun householdConfirm(@PathVariable id: UUID): ResponseEntity<Map<String, String>> {
        val ctx = TenantContextHolder.require()

        // Household only, restricted to own debtorId
        roleGuard.requireHousehold(id)
        // Invariant (§15): Household confirm is NEVER blocked by vendor subscription expiry
        planGuard.checkMutationAllowed(ctx.tenantId, ctx.role)

        return ResponseEntity.ok(
            mapOf("status" to "CONFIRMED", "debtor_id" to id.toString())
        )
    }

    @GetMapping("/{id}/export-csv", produces = ["text/csv; charset=UTF-8"])
    fun exportCsv(@PathVariable id: UUID): ResponseEntity<String> {
        val ctx = TenantContextHolder.require()

        // If caller is HOUSEHOLD, strictly verify debtor ownership (§24)
        if (ctx.role == "HOUSEHOLD") {
            roleGuard.requireHousehold(id)
        }

        val debtor = debtorRepository.findByTenantIdAndId(ctx.tenantId, id)
            ?: return ResponseEntity.notFound().build()

        val entries = ledgerEntryRepository.findAllByTenantIdAndDebtorIdOrderByServiceDateAsc(ctx.tenantId, id)
        val itemsById = itemRepository.findAllByTenantId(ctx.tenantId).associateBy { it.id }

        val sb = StringBuilder()
        sb.append("Date,Item,Quantity,Rate (Rs),Amount (Rs),Status\n")
        for (entry in entries) {
            val itemName = itemsById[entry.itemId]?.name ?: "Milk"
            val escapedItem = if (itemName.contains(",") || itemName.contains("\"")) {
                "\"" + itemName.replace("\"", "\"\"") + "\""
            } else {
                itemName
            }
            val qtyStr = BigDecimal.valueOf(entry.qtyMilli).movePointLeft(3).stripTrailingZeros().toPlainString()
            val rateStr = BigDecimal.valueOf(entry.ratePaise).movePointLeft(2).setScale(2).toPlainString()
            val amountStr = BigDecimal.valueOf(entry.amountPaise).movePointLeft(2).setScale(2).toPlainString()
            val status = entry.confirmState

            sb.append("${entry.serviceDate},$escapedItem,$qtyStr,$rateStr,$amountStr,$status\n")
        }

        val headers = HttpHeaders().apply {
            set(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"debtor_${id}_ledger.csv\"")
        }

        return ResponseEntity.ok()
            .headers(headers)
            .body(sb.toString())
    }
}
