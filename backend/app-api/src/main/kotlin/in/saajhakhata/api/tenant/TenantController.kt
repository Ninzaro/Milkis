package `in`.saajhakhata.api.tenant

import `in`.saajhakhata.domain.id.UuidV7
import `in`.saajhakhata.persist.entity.MembershipEntity
import `in`.saajhakhata.persist.entity.SubscriptionEntity
import `in`.saajhakhata.persist.entity.TenantEntity
import `in`.saajhakhata.persist.repository.ItemRepository
import `in`.saajhakhata.persist.repository.MembershipRepository
import `in`.saajhakhata.persist.repository.SubscriptionRepository
import `in`.saajhakhata.persist.repository.TenantRepository
import `in`.saajhakhata.security.auth.AuthService
import `in`.saajhakhata.security.dpdp.DpdpDeletionService
import `in`.saajhakhata.security.guard.RoleGuard
import `in`.saajhakhata.security.jwt.AuthenticatedUser
import `in`.saajhakhata.security.jwt.JwtService
import `in`.saajhakhata.security.jwt.RoleClaim
import `in`.saajhakhata.security.tenant.TenantContextHolder
import jakarta.servlet.http.HttpServletRequest
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import java.time.Duration
import java.time.Instant
import java.util.UUID
import org.springframework.http.ResponseEntity
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

data class UpdateTenantSettingsRequest(
    val helper_can_cash: Boolean? = null
)

data class TenantSettingsResponse(
    val tenant_id: UUID,
    val helper_can_cash: Boolean
)

data class CreateTenantRequest(
    @field:NotBlank(message = "name is required")
    val name: String,
    val vertical: String = "milk"
)

data class TenantResponse(
    val id: UUID,
    val name: String,
    val vertical: String,
    val role: String,
    val access_token: String
)

data class MeResponse(
    val user_id: UUID,
    val phone: String?,
    val roles: List<RoleClaim>
)

@RestController
@RequestMapping("/v1")
class TenantController(
    private val tenantRepository: TenantRepository,
    private val membershipRepository: MembershipRepository,
    private val itemRepository: ItemRepository,
    private val subscriptionRepository: SubscriptionRepository,
    private val jwtService: JwtService,
    private val authService: AuthService,
    private val roleGuard: RoleGuard,
    private val dpdpDeletionService: DpdpDeletionService
) {

    @PostMapping("/tenants/delete")
    fun initiateDeletion(): ResponseEntity<Map<String, String>> {
        roleGuard.requireOwner()
        val ctx = TenantContextHolder.require()
        val tenant = dpdpDeletionService.initiateTenantDeletion(ctx.tenantId, ctx.user.userId)
        return ResponseEntity.ok(
            mapOf(
                "status" to tenant.status,
                "tenant_id" to tenant.id.toString(),
                "tombstone_until" to tenant.tombstoneUntil.toString()
            )
        )
    }

    @PostMapping("/tenants/cancel-delete")
    fun cancelDeletion(): ResponseEntity<Map<String, String>> {
        roleGuard.requireOwner()
        val ctx = TenantContextHolder.require()
        val tenant = dpdpDeletionService.cancelTenantDeletion(ctx.tenantId, ctx.user.userId)
        return ResponseEntity.ok(
            mapOf(
                "status" to tenant.status,
                "tenant_id" to tenant.id.toString()
            )
        )
    }

    @PatchMapping("/tenants/settings")
    @Transactional
    fun updateTenantSettings(
        @RequestBody req: UpdateTenantSettingsRequest
    ): ResponseEntity<TenantSettingsResponse> {
        roleGuard.requireOwner()
        val ctx = TenantContextHolder.require()
        val tenant = tenantRepository.findById(ctx.tenantId).orElse(null)
            ?: return ResponseEntity.notFound().build()

        val updated = tenant.copy(
            helperCanCash = req.helper_can_cash ?: tenant.helperCanCash,
            updatedAt = Instant.now()
        )
        tenantRepository.save(updated)

        return ResponseEntity.ok(
            TenantSettingsResponse(
                tenant_id = updated.id,
                helper_can_cash = updated.helperCanCash
            )
        )
    }

    @GetMapping("/tenants/settings")
    fun getTenantSettings(): ResponseEntity<TenantSettingsResponse> {
        val ctx = TenantContextHolder.require()
        val tenant = tenantRepository.findById(ctx.tenantId).orElse(null)
            ?: return ResponseEntity.notFound().build()

        return ResponseEntity.ok(
            TenantSettingsResponse(
                tenant_id = tenant.id,
                helper_can_cash = tenant.helperCanCash
            )
        )
    }

    @GetMapping("/me")
    fun getMe(request: HttpServletRequest): ResponseEntity<MeResponse> {
        val user = request.getAttribute("authenticatedUser") as AuthenticatedUser
        val currentRoles = authService.resolveUserRoles(user.userId, user.phone)
        return ResponseEntity.ok(
            MeResponse(
                user_id = user.userId,
                phone = user.phone,
                roles = currentRoles
            )
        )
    }

    @PostMapping("/tenants")
    @Transactional
    fun createTenant(
        @Valid @RequestBody req: CreateTenantRequest,
        request: HttpServletRequest
    ): ResponseEntity<TenantResponse> {
        val user = request.getAttribute("authenticatedUser") as AuthenticatedUser
        val now = Instant.now()
        val tenantId = UuidV7.newId()

        // 1. Create Tenant
        val vertical = req.vertical.trim().ifBlank { "milk" }
        tenantRepository.insert(
            id = tenantId,
            name = req.name.trim(),
            vertical = vertical,
            syncRev = 0,
            helperCanCash = true,
            status = "ACTIVE",
            tombstoneUntil = null,
            purgedAt = null,
            createdAt = now,
            updatedAt = now
        )

        // 2. Assign OWNER membership
        membershipRepository.insert(
            id = UuidV7.newId(),
            tenantId = tenantId,
            userId = user.userId,
            phone = user.phone,
            role = "OWNER",
            status = "ACTIVE",
            createdAt = now,
            updatedAt = now
        )

        // 3. Initialize 14-day free trial subscription (§15)
        val trialEndsAt = now.plus(Duration.ofDays(14))
        subscriptionRepository.insert(
            id = UuidV7.newId(),
            tenantId = tenantId,
            planId = "trial",
            status = "TRIAL",
            trialEndsAt = trialEndsAt,
            currentPeriodEndsAt = trialEndsAt,
            razorpaySubId = null,
            createdAt = now,
            updatedAt = now
        )

        // 4. Seed catalog items from catalog_seed for the vertical (Design §10, line 519)
        itemRepository.seedFromCatalog(tenantId, vertical, now)

        // 5. Issue updated JWT token including new OWNER role
        val updatedRoles = authService.resolveUserRoles(user.userId, user.phone)
        val newAccessToken = jwtService.createAccessToken(user.userId, user.phone, updatedRoles)

        return ResponseEntity.ok(
            TenantResponse(
                id = tenantId,
                name = req.name.trim(),
                vertical = vertical,
                role = "OWNER",
                access_token = newAccessToken
            )
        )
    }
}
