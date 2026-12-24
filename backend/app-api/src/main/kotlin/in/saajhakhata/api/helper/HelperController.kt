package `in`.saajhakhata.api.helper

import `in`.saajhakhata.domain.id.UuidV7
import `in`.saajhakhata.persist.entity.AuditEventEntity
import `in`.saajhakhata.persist.entity.MembershipEntity
import `in`.saajhakhata.persist.repository.AppUserRepository
import `in`.saajhakhata.persist.repository.AuditEventRepository
import `in`.saajhakhata.persist.repository.LoginLinkRepository
import `in`.saajhakhata.persist.repository.MembershipRepository
import `in`.saajhakhata.security.phone.PhoneUtils
import `in`.saajhakhata.security.guard.PlanGuard
import `in`.saajhakhata.security.guard.RoleGuard
import `in`.saajhakhata.security.tenant.TenantContextHolder
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException
import java.time.Instant
import java.util.UUID

data class InviteHelperRequest(
    @field:NotBlank(message = "phone is required")
    val phone: String,
    val name: String? = null
)

data class HelperDto(
    val id: UUID,
    val tenant_id: UUID,
    val phone: String,
    val name: String? = null,
    val role: String,
    val status: String,
    val created_at: Instant,
    val updated_at: Instant
)

@RestController
@RequestMapping("/v1/helpers")
class HelperController(
    private val membershipRepository: MembershipRepository,
    private val loginLinkRepository: LoginLinkRepository,
    private val appUserRepository: AppUserRepository,
    private val auditEventRepository: AuditEventRepository,
    private val roleGuard: RoleGuard,
    private val planGuard: PlanGuard
) {

    @GetMapping
    fun listHelpers(): ResponseEntity<List<HelperDto>> {
        roleGuard.requireOwner()
        val ctx = TenantContextHolder.require()
        val helpers = membershipRepository.findAllByTenantIdAndRole(ctx.tenantId, "HELPER")
        return ResponseEntity.ok(
            helpers.map {
                HelperDto(
                    id = it.id,
                    tenant_id = it.tenantId,
                    phone = it.phone.orEmpty(),
                    role = it.role,
                    status = it.status,
                    created_at = it.createdAt,
                    updated_at = it.updatedAt
                )
            }
        )
    }

    @PostMapping
    @Transactional
    fun inviteHelper(
        @Valid @RequestBody req: InviteHelperRequest
    ): ResponseEntity<HelperDto> {
        roleGuard.requireOwner()
        val ctx = TenantContextHolder.require()

        val normalizedPhone = PhoneUtils.normalizeInE164(req.phone)
            ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid Indian phone number: ${req.phone}")

        val existing = membershipRepository.findByTenantIdAndPhoneAndRole(ctx.tenantId, normalizedPhone, "HELPER")
        val now = Instant.now()

        val membership = if (existing != null) {
            if (existing.status == "ACTIVE") {
                throw ResponseStatusException(HttpStatus.CONFLICT, "Helper with phone $normalizedPhone already active for this tenant")
            }
            // If previously REVOKED, check plan cap before re-activating
            planGuard.checkCanAddHelper(ctx.tenantId)
            membershipRepository.save(
                existing.copy(
                    status = "ACTIVE",
                    updatedAt = now
                )
            )
        } else {
            // New helper: check plan seat limit
            planGuard.checkCanAddHelper(ctx.tenantId)

            val existingUser = appUserRepository.findByPhone(normalizedPhone)
            membershipRepository.save(
                MembershipEntity(
                    id = UuidV7.newId(),
                    tenantId = ctx.tenantId,
                    userId = existingUser?.id,
                    phone = normalizedPhone,
                    role = "HELPER",
                    status = "ACTIVE",
                    createdAt = now,
                    updatedAt = now
                )
            )
        }

        // Audit log: count/actor only, never leak private keys or plain text secrets
        auditEventRepository.save(
            AuditEventEntity(
                id = UuidV7.newId(),
                tenantId = ctx.tenantId,
                actorUserId = ctx.user.userId,
                actorRole = "OWNER",
                action = "HELPER_INVITED",
                entityType = "MEMBERSHIP",
                entityId = membership.id,
                details = """{"helper_id":"${membership.id}"}""",
                createdAt = now
            )
        )

        return ResponseEntity.status(HttpStatus.CREATED).body(
            HelperDto(
                id = membership.id,
                tenant_id = membership.tenantId,
                phone = membership.phone.orEmpty(),
                name = req.name?.trim()?.ifBlank { null },
                role = membership.role,
                status = membership.status,
                created_at = membership.createdAt,
                updated_at = membership.updatedAt
            )
        )
    }

    @PostMapping("/{id}/revoke")
    @Transactional
    fun revokeHelper(@PathVariable id: UUID): ResponseEntity<HelperDto> {
        roleGuard.requireOwner()
        val ctx = TenantContextHolder.require()

        val membership = membershipRepository.findById(id).orElse(null)
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Helper membership not found")

        if (membership.tenantId != ctx.tenantId || membership.role != "HELPER") {
            throw ResponseStatusException(HttpStatus.FORBIDDEN, "Target membership does not belong to this tenant or is not a helper")
        }

        val now = Instant.now()
        val revoked = membershipRepository.save(
            membership.copy(
                status = "REVOKED",
                updatedAt = now
            )
        )

        // Else a helper added again later would open on the old phone too
        loginLinkRepository.revokeAll(id, now)

        auditEventRepository.save(
            AuditEventEntity(
                id = UuidV7.newId(),
                tenantId = ctx.tenantId,
                actorUserId = ctx.user.userId,
                actorRole = "OWNER",
                action = "HELPER_REVOKED",
                entityType = "MEMBERSHIP",
                entityId = revoked.id,
                details = """{"helper_id":"${revoked.id}"}""",
                createdAt = now
            )
        )

        return ResponseEntity.ok(
            HelperDto(
                id = revoked.id,
                tenant_id = revoked.tenantId,
                phone = revoked.phone.orEmpty(),
                role = revoked.role,
                status = revoked.status,
                created_at = revoked.createdAt,
                updated_at = revoked.updatedAt
            )
        )
    }
}
