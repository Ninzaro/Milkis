package `in`.saajhakhata.security.dpdp

import `in`.saajhakhata.domain.id.UuidV7
import `in`.saajhakhata.persist.entity.AuditEventEntity
import `in`.saajhakhata.persist.entity.TenantEntity
import `in`.saajhakhata.persist.repository.AuditEventRepository
import `in`.saajhakhata.persist.repository.DebtorRepository
import `in`.saajhakhata.persist.repository.MembershipRepository
import `in`.saajhakhata.persist.repository.TenantRepository
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

data class PurgeResult(
    val purgedTenantsCount: Int
)

/**
 * Service managing DPDP 2023 compliant data deletion and 30-day tombstone lifecycle.
 * Invariant K21: Zero partition DROP in v1! Financial records (ledger_entry, payment, mutation_ack)
 * remain intact on the tombstone UUID for at least 8 years per Indian Income Tax Act (Section 44AA).
 * Only PII fields in membership and debtor are sanitized upon tombstone expiration.
 */
@Service
class DpdpDeletionService(
    private val tenantRepository: TenantRepository,
    private val membershipRepository: MembershipRepository,
    private val debtorRepository: DebtorRepository,
    private val auditEventRepository: AuditEventRepository
) {
    private val logger = LoggerFactory.getLogger(DpdpDeletionService::class.java)

    companion object {
        const val TOMBSTONE_DURATION_DAYS = 30L
        val SYSTEM_USER_ID: UUID = UUID(0L, 0L)
    }

    /**
     * Initiates a 30-day tombstone deletion period for the given tenant.
     */
    @Transactional
    fun initiateTenantDeletion(
        tenantId: UUID,
        actorUserId: UUID,
        now: Instant = Instant.now()
    ): TenantEntity {
        val tenant = tenantRepository.findById(tenantId).orElseThrow {
            IllegalArgumentException("Tenant not found: $tenantId")
        }

        if (tenant.status == "PURGED") {
            throw IllegalStateException("Tenant has already been purged: $tenantId")
        }
        if (tenant.status == "TOMBSTONE") {
            throw IllegalStateException("Tenant is already in tombstone state: $tenantId")
        }

        val tombstoneUntil = now.plus(TOMBSTONE_DURATION_DAYS, ChronoUnit.DAYS)
        val updated = tenant.copy(
            status = "TOMBSTONE",
            tombstoneUntil = tombstoneUntil,
            updatedAt = now
        )
        val saved = tenantRepository.save(updated)

        auditEventRepository.save(
            AuditEventEntity(
                id = UuidV7.newId(),
                tenantId = tenantId,
                actorUserId = actorUserId,
                actorRole = "OWNER",
                action = "DPDP_TENANT_DELETION_INITIATED",
                entityType = "TENANT",
                entityId = tenantId,
                details = """{"tombstone_until":"$tombstoneUntil"}""",
                createdAt = now
            )
        )

        logger.info("Initiated 30-day tombstone for tenant {} until {}", tenantId, tombstoneUntil)
        return saved
    }

    /**
     * Cancels an active tombstone deletion, restoring the tenant to ACTIVE status.
     */
    @Transactional
    fun cancelTenantDeletion(
        tenantId: UUID,
        actorUserId: UUID,
        now: Instant = Instant.now()
    ): TenantEntity {
        val tenant = tenantRepository.findById(tenantId).orElseThrow {
            IllegalArgumentException("Tenant not found: $tenantId")
        }

        if (tenant.status != "TOMBSTONE") {
            throw IllegalStateException("Tenant is not in tombstone state: $tenantId (current status: ${tenant.status})")
        }

        val updated = tenant.copy(
            status = "ACTIVE",
            tombstoneUntil = null,
            updatedAt = now
        )
        val saved = tenantRepository.save(updated)

        auditEventRepository.save(
            AuditEventEntity(
                id = UuidV7.newId(),
                tenantId = tenantId,
                actorUserId = actorUserId,
                actorRole = "OWNER",
                action = "DPDP_TENANT_DELETION_CANCELLED",
                entityType = "TENANT",
                entityId = tenantId,
                details = null,
                createdAt = now
            )
        )

        logger.info("Cancelled tombstone for tenant {}, restored to ACTIVE", tenantId)
        return saved
    }

    /**
     * Background purge job method: scans for expired tombstones and strips PII.
     * Preserves financial audit trails (ledger_entry, payment, mutation_ack) for 8 years (Section 44AA).
     */
    @Transactional
    fun purgeExpiredTombstones(asOf: Instant = Instant.now()): PurgeResult {
        val expiredTenants = tenantRepository.findAllByStatusAndTombstoneUntilLessThanEqual("TOMBSTONE", asOf)
        if (expiredTenants.isEmpty()) {
            return PurgeResult(purgedTenantsCount = 0)
        }

        var purgedCount = 0
        for (tenant in expiredTenants) {
            val tenantId = tenant.id
            logger.info("Purging PII for expired tombstone tenant {}", tenantId)

            // 1. Sanitize memberships (phone masked, status revoked)
            membershipRepository.anonymizeTenantMemberships(
                tenantId = tenantId,
                anonymizedPhone = "+910000000000",
                updatedAt = asOf
            )

            // 2. Sanitize debtors (name anonymized, address/notes nulled)
            debtorRepository.anonymizeTenantDebtors(
                tenantId = tenantId,
                anonymizedName = "Deleted Household",
                updatedAt = asOf
            )

            // 3. Mark tenant as PURGED, anonymize tenant name
            val purgedTenant = tenant.copy(
                name = "Deleted Tenant",
                status = "PURGED",
                purgedAt = asOf,
                updatedAt = asOf
            )
            tenantRepository.save(purgedTenant)

            // 4. Audit trail entry
            auditEventRepository.save(
                AuditEventEntity(
                    id = UuidV7.newId(),
                    tenantId = tenantId,
                    actorUserId = SYSTEM_USER_ID,
                    actorRole = "SYSTEM",
                    action = "DPDP_TENANT_PURGED",
                    entityType = "TENANT",
                    entityId = tenantId,
                    details = """{"purged_at":"$asOf"}""",
                    createdAt = asOf
                )
            )

            purgedCount++
        }

        logger.info("Completed DPDP purge. Purged {} tenants.", purgedCount)
        return PurgeResult(purgedTenantsCount = purgedCount)
    }
}
