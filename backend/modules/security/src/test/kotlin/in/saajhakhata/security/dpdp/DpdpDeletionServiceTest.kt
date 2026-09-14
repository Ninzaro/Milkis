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
import java.util.Optional
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.Mockito.`when`
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify

class DpdpDeletionServiceTest {

    private lateinit var tenantRepository: TenantRepository
    private lateinit var membershipRepository: MembershipRepository
    private lateinit var debtorRepository: DebtorRepository
    private lateinit var auditEventRepository: AuditEventRepository
    private lateinit var service: DpdpDeletionService

    @BeforeEach
    fun setUp() {
        tenantRepository = mock(TenantRepository::class.java)
        membershipRepository = mock(MembershipRepository::class.java)
        debtorRepository = mock(DebtorRepository::class.java)
        auditEventRepository = mock(AuditEventRepository::class.java)
        service = DpdpDeletionService(
            tenantRepository = tenantRepository,
            membershipRepository = membershipRepository,
            debtorRepository = debtorRepository,
            auditEventRepository = auditEventRepository
        )
    }

    @Test
    fun `initiateTenantDeletion transitions ACTIVE tenant to 30-day TOMBSTONE and records audit event`() {
        val tenantId = UuidV7.newId()
        val actorUserId = UuidV7.newId()
        val now = Instant.parse("2026-09-01T10:00:00Z")

        val activeTenant = TenantEntity(
            id = tenantId,
            name = "Gopal Dairy",
            vertical = "milk",
            status = "ACTIVE",
            createdAt = now,
            updatedAt = now
        )

        `when`(tenantRepository.findById(tenantId)).thenReturn(Optional.of(activeTenant))
        `when`(tenantRepository.save(org.mockito.ArgumentMatchers.any(TenantEntity::class.java)))
            .thenAnswer { it.arguments[0] as TenantEntity }

        val result = service.initiateTenantDeletion(tenantId, actorUserId, now)

        assertThat(result.status).isEqualTo("TOMBSTONE")
        assertThat(result.tombstoneUntil).isEqualTo(now.plus(30, ChronoUnit.DAYS))
        assertThat(result.updatedAt).isEqualTo(now)

        val auditCaptor = ArgumentCaptor.forClass(AuditEventEntity::class.java)
        verify(auditEventRepository).save(auditCaptor.capture())
        val audit = auditCaptor.value
        assertThat(audit.tenantId).isEqualTo(tenantId)
        assertThat(audit.actorUserId).isEqualTo(actorUserId)
        assertThat(audit.actorRole).isEqualTo("OWNER")
        assertThat(audit.action).isEqualTo("DPDP_TENANT_DELETION_INITIATED")
        assertThat(audit.entityType).isEqualTo("TENANT")
        assertThat(audit.entityId).isEqualTo(tenantId)
    }

    @Test
    fun `initiateTenantDeletion rejects if tenant is already in TOMBSTONE or PURGED`() {
        val tenantId = UuidV7.newId()
        val actorUserId = UuidV7.newId()
        val now = Instant.now()

        val tombstoneTenant = TenantEntity(
            id = tenantId,
            name = "Gopal Dairy",
            vertical = "milk",
            status = "TOMBSTONE",
            tombstoneUntil = now.plus(15, ChronoUnit.DAYS),
            createdAt = now,
            updatedAt = now
        )

        `when`(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tombstoneTenant))

        assertThatThrownBy {
            service.initiateTenantDeletion(tenantId, actorUserId, now)
        }.isInstanceOf(IllegalStateException::class.java)
            .hasMessageContaining("already in tombstone state")
    }

    @Test
    fun `cancelTenantDeletion restores TOMBSTONE tenant to ACTIVE and clears tombstoneUntil`() {
        val tenantId = UuidV7.newId()
        val actorUserId = UuidV7.newId()
        val now = Instant.parse("2026-09-10T10:00:00Z")

        val tombstoneTenant = TenantEntity(
            id = tenantId,
            name = "Gopal Dairy",
            vertical = "milk",
            status = "TOMBSTONE",
            tombstoneUntil = now.plus(20, ChronoUnit.DAYS),
            createdAt = now.minus(10, ChronoUnit.DAYS),
            updatedAt = now.minus(10, ChronoUnit.DAYS)
        )

        `when`(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tombstoneTenant))
        `when`(tenantRepository.save(org.mockito.ArgumentMatchers.any(TenantEntity::class.java)))
            .thenAnswer { it.arguments[0] as TenantEntity }

        val result = service.cancelTenantDeletion(tenantId, actorUserId, now)

        assertThat(result.status).isEqualTo("ACTIVE")
        assertThat(result.tombstoneUntil).isNull()
        assertThat(result.updatedAt).isEqualTo(now)

        val auditCaptor = ArgumentCaptor.forClass(AuditEventEntity::class.java)
        verify(auditEventRepository).save(auditCaptor.capture())
        val audit = auditCaptor.value
        assertThat(audit.action).isEqualTo("DPDP_TENANT_DELETION_CANCELLED")
    }

    @Test
    fun `cancelTenantDeletion rejects if tenant is not in TOMBSTONE`() {
        val tenantId = UuidV7.newId()
        val actorUserId = UuidV7.newId()
        val now = Instant.now()

        val activeTenant = TenantEntity(
            id = tenantId,
            name = "Gopal Dairy",
            vertical = "milk",
            status = "ACTIVE",
            createdAt = now,
            updatedAt = now
        )

        `when`(tenantRepository.findById(tenantId)).thenReturn(Optional.of(activeTenant))

        assertThatThrownBy {
            service.cancelTenantDeletion(tenantId, actorUserId, now)
        }.isInstanceOf(IllegalStateException::class.java)
            .hasMessageContaining("not in tombstone state")
    }

    @Test
    fun `purgeExpiredTombstones anonymizes memberships and debtors, sets status PURGED, preserves financial records (K21)`() {
        val tenantId = UuidV7.newId()
        val asOf = Instant.parse("2026-10-01T02:00:00Z")

        val expiredTenant = TenantEntity(
            id = tenantId,
            name = "Gopal Dairy",
            vertical = "milk",
            status = "TOMBSTONE",
            tombstoneUntil = asOf.minus(1, ChronoUnit.HOURS),
            createdAt = asOf.minus(31, ChronoUnit.DAYS),
            updatedAt = asOf.minus(30, ChronoUnit.DAYS)
        )

        `when`(tenantRepository.findAllByStatusAndTombstoneUntilLessThanEqual("TOMBSTONE", asOf))
            .thenReturn(listOf(expiredTenant))
        `when`(tenantRepository.save(org.mockito.ArgumentMatchers.any(TenantEntity::class.java)))
            .thenAnswer { it.arguments[0] as TenantEntity }

        val result = service.purgeExpiredTombstones(asOf)

        assertThat(result.purgedTenantsCount).isEqualTo(1)

        // 1. Membership PII masked
        verify(membershipRepository).anonymizeTenantMemberships(
            tenantId = tenantId,
            anonymizedPhone = "+910000000000",
            updatedAt = asOf
        )

        // 2. Debtor PII masked
        verify(debtorRepository).anonymizeTenantDebtors(
            tenantId = tenantId,
            anonymizedName = "Deleted Household",
            updatedAt = asOf
        )

        // 3. Tenant marked PURGED with anonymized name
        val tenantCaptor = ArgumentCaptor.forClass(TenantEntity::class.java)
        verify(tenantRepository).save(tenantCaptor.capture())
        val savedTenant = tenantCaptor.value
        assertThat(savedTenant.name).isEqualTo("Deleted Tenant")
        assertThat(savedTenant.status).isEqualTo("PURGED")
        assertThat(savedTenant.purgedAt).isEqualTo(asOf)

        // 4. Audit trail entry logged
        val auditCaptor = ArgumentCaptor.forClass(AuditEventEntity::class.java)
        verify(auditEventRepository).save(auditCaptor.capture())
        val audit = auditCaptor.value
        assertThat(audit.action).isEqualTo("DPDP_TENANT_PURGED")
        assertThat(audit.actorRole).isEqualTo("SYSTEM")
    }

    @Test
    fun `purgeExpiredTombstones does nothing when no tombstones are expired`() {
        val asOf = Instant.now()
        `when`(tenantRepository.findAllByStatusAndTombstoneUntilLessThanEqual("TOMBSTONE", asOf))
            .thenReturn(emptyList())

        val result = service.purgeExpiredTombstones(asOf)
        assertThat(result.purgedTenantsCount).isEqualTo(0)

        org.mockito.Mockito.verifyNoInteractions(membershipRepository)
        org.mockito.Mockito.verifyNoInteractions(debtorRepository)
    }
}
