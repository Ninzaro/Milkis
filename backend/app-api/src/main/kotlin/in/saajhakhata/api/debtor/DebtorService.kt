package `in`.saajhakhata.api.debtor

import `in`.saajhakhata.domain.id.UuidV7
import `in`.saajhakhata.persist.entity.DebtorEntity
import `in`.saajhakhata.persist.repository.AuditEventRepository
import `in`.saajhakhata.persist.repository.DebtorRepository
import `in`.saajhakhata.persist.repository.LedgerEntryRepository
import `in`.saajhakhata.persist.repository.LoginLinkRepository
import `in`.saajhakhata.persist.repository.MembershipRepository
import `in`.saajhakhata.persist.repository.SyncEventRepository
import `in`.saajhakhata.persist.repository.TenantRepository
import `in`.saajhakhata.security.guard.PlanGuard
import `in`.saajhakhata.security.guard.SecurityRuleException
import `in`.saajhakhata.security.phone.PhoneUtils
import java.time.Instant
import java.util.UUID
import org.springframework.stereotype.Service

/** The household cannot be added as sent: INVALID_NAME, INVALID_PHONE or PHONE_EXISTS. */
class DebtorRefusedException(errorCode: String, message: String) : SecurityRuleException(errorCode, message)

/**
 * Adds households for both the REST endpoint and offline sync, so the same rules apply to both.
 * Runs inside the caller's transaction.
 */
@Service
class DebtorService(
    private val debtorRepository: DebtorRepository,
    private val membershipRepository: MembershipRepository,
    private val tenantRepository: TenantRepository,
    private val syncEventRepository: SyncEventRepository,
    private val ledgerEntryRepository: LedgerEntryRepository,
    private val loginLinkRepository: LoginLinkRepository,
    private val auditEventRepository: AuditEventRepository,
    private val planGuard: PlanGuard
) {

    /**
     * [id] is chosen by the phone, so a repeated request returns the household added the first time.
     */
    fun create(
        tenantId: UUID,
        role: String,
        id: UUID?,
        name: String,
        phone: String,
        routeSeq: Int,
        address: String?,
        notes: String?
    ): DebtorEntity {
        id?.let { debtorRepository.findByTenantIdAndId(tenantId, it) }?.let { return it }

        // Enforce plan limits and active subscription (§15)
        planGuard.checkCanAddHousehold(tenantId)
        planGuard.checkMutationAllowed(tenantId, role)

        if (name.isBlank()) throw DebtorRefusedException("INVALID_NAME", "Name is required")
        val normalizedPhone = PhoneUtils.normalizeInE164(phone)
            ?: throw DebtorRefusedException("INVALID_PHONE", "Not a valid Indian mobile number")

        val now = Instant.now()

        // Create or link primary membership (Invariant §6: debtor has NO phone column)
        val existing = membershipRepository.findByTenantIdAndPhoneAndRole(tenantId, normalizedPhone, "HOUSEHOLD")
        if (existing != null && debtorRepository.findByTenantIdAndPrimaryMembershipId(tenantId, existing.id) != null) {
            throw DebtorRefusedException("PHONE_EXISTS", "A household with this number already exists")
        }
        val membershipId = existing?.id ?: UuidV7.newId().also {
            membershipRepository.insert(
                id = it,
                tenantId = tenantId,
                userId = null, // linked when household logs in
                phone = normalizedPhone,
                role = "HOUSEHOLD",
                status = "ACTIVE",
                createdAt = now,
                updatedAt = now
            )
        }

        val debtor = DebtorEntity(
            id = id ?: UuidV7.newId(),
            tenantId = tenantId,
            primaryMembershipId = membershipId,
            name = name.trim(),
            routeSeq = routeSeq,
            address = address?.trim(),
            notes = notes?.trim(),
            createdAt = now,
            updatedAt = now
        )
        debtorRepository.insert(
            id = debtor.id,
            tenantId = tenantId,
            primaryMembershipId = membershipId,
            name = debtor.name,
            routeSeq = debtor.routeSeq,
            address = debtor.address,
            notes = debtor.notes,
            createdAt = now,
            updatedAt = now
        )
        announce(tenantId, debtor.id, now)
        return debtor
    }

    /**
     * Removes a household and stops billing its deliveries, as the phone does. False if it does not exist.
     */
    fun delete(tenantId: UUID, debtorId: UUID, ownerUserId: UUID): Boolean {
        val debtor = debtorRepository.findByTenantIdAndId(tenantId, debtorId) ?: return false
        val now = Instant.now()
        val voided = ledgerEntryRepository.voidAllForDebtor(tenantId, debtorId, now)
        loginLinkRepository.revokeAll(debtor.primaryMembershipId, now)
        debtorRepository.deleteById(debtor.id)
        syncEventRepository.insertSyncEvent(
            tenantId = tenantId,
            rev = tenantRepository.incrementSyncRev(tenantId),
            debtorId = debtorId,
            visibility = "DEBTOR",
            op = "DELETE_DEBTOR",
            rowPk = debtorId,
            payload = """{"id":"$debtorId"}""",
            createdAt = now
        )
        auditEventRepository.insert(
            id = UuidV7.newId(),
            tenantId = tenantId,
            actorUserId = ownerUserId,
            actorRole = "OWNER",
            action = "DEBTOR_DELETE",
            entityType = "DEBTOR",
            entityId = debtorId,
            details = """{"voided_entries":$voided}""",
            createdAt = now
        )
        return true
    }

    /**
     * Tells the dairy's phones that a household was added or changed. The event holds only the id:
     * name and phone are read when a phone pulls, so account deletion leaves no copy of them behind.
     */
    fun announce(tenantId: UUID, debtorId: UUID, now: Instant) {
        syncEventRepository.insertSyncEvent(
            tenantId = tenantId,
            rev = tenantRepository.incrementSyncRev(tenantId),
            debtorId = debtorId,
            visibility = "DEBTOR",
            op = "UPSERT_DEBTOR",
            rowPk = debtorId,
            payload = """{"id":"$debtorId"}""",
            createdAt = now
        )
    }
}
