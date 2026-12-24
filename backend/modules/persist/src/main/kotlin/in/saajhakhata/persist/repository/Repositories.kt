package `in`.saajhakhata.persist.repository

import `in`.saajhakhata.persist.entity.AppUserEntity
import `in`.saajhakhata.persist.entity.AuditEventEntity
import `in`.saajhakhata.persist.entity.DebtorBalance
import `in`.saajhakhata.persist.entity.DebtorEntity
import `in`.saajhakhata.persist.entity.DebtorItemEntity
import `in`.saajhakhata.persist.entity.DeviceSessionEntity
import `in`.saajhakhata.persist.entity.GatewayEventEntity
import `in`.saajhakhata.persist.entity.IntentEntity
import `in`.saajhakhata.persist.entity.ItemEntity
import `in`.saajhakhata.persist.entity.LedgerEntryEntity
import `in`.saajhakhata.persist.entity.LoginLinkEntity
import `in`.saajhakhata.persist.entity.MembershipEntity
import `in`.saajhakhata.persist.entity.MutationAckEntity
import `in`.saajhakhata.persist.entity.PaymentEntity
import `in`.saajhakhata.persist.entity.PlanEntity
import `in`.saajhakhata.persist.entity.SkipWindowEntity
import `in`.saajhakhata.persist.entity.SubscriptionEntity
import `in`.saajhakhata.persist.entity.SyncEventEntity
import `in`.saajhakhata.persist.entity.TenantEntity
import `in`.saajhakhata.persist.entity.UserDeviceTokenEntity
import java.sql.Timestamp
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import org.springframework.data.jdbc.repository.query.Modifying
import org.springframework.data.jdbc.repository.query.Query
import org.springframework.data.repository.CrudRepository
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcOperations
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository

@Repository
interface TenantRepository : CrudRepository<TenantEntity, UUID> {
    // Not @Modifying: RETURNING gives a result, which an update call rejects
    @Query("UPDATE tenant SET sync_rev = sync_rev + 1 WHERE id = :tenantId RETURNING sync_rev")
    fun incrementSyncRev(tenantId: UUID): Long

    fun findAllByStatusAndTombstoneUntilLessThanEqual(status: String, asOf: Instant): List<TenantEntity>

    @Modifying
    @Query("""
        INSERT INTO tenant (id, name, vertical, sync_rev, helper_can_cash, status, tombstone_until, purged_at, created_at, updated_at)
        VALUES (:id, :name, :vertical, :syncRev, :helperCanCash, :status, :tombstoneUntil, :purgedAt, :createdAt, :updatedAt)
    """)
    fun insert(
        id: UUID,
        name: String,
        vertical: String,
        syncRev: Long,
        helperCanCash: Boolean,
        status: String,
        tombstoneUntil: Instant?,
        purgedAt: Instant?,
        createdAt: Instant,
        updatedAt: Instant
    ): Int
}

@Repository
interface ItemRepository : CrudRepository<ItemEntity, UUID> {
    fun findAllByTenantId(tenantId: UUID): List<ItemEntity>
    fun findByTenantIdAndSku(tenantId: UUID, sku: String): ItemEntity?
    fun findByTenantIdAndId(tenantId: UUID, id: UUID): ItemEntity?

    @Modifying
    @Query("""
        INSERT INTO item (id, tenant_id, sku, name, unit_code, step_milli, max_qty_milli, always_on_route, aliases, qty_precision, default_rate_paise, created_at, updated_at)
        VALUES (:id, :tenantId, :sku, :name, :unitCode, :stepMilli, :maxQtyMilli, :alwaysOnRoute, :aliases, :qtyPrecision, :defaultRatePaise, :createdAt, :updatedAt)
    """)
    fun insert(
        id: UUID,
        tenantId: UUID,
        sku: String,
        name: String,
        unitCode: String,
        stepMilli: Long,
        maxQtyMilli: Long,
        alwaysOnRoute: Boolean,
        aliases: Array<String>,
        qtyPrecision: Int,
        defaultRatePaise: Long,
        createdAt: Instant,
        updatedAt: Instant
    ): Int

    @Modifying
    @Query("""
        INSERT INTO item (id, tenant_id, sku, name, unit_code, step_milli, max_qty_milli, always_on_route, aliases, qty_precision, default_rate_paise, created_at, updated_at)
        SELECT gen_random_uuid(), :tenantId, sku, name, unit_code, step_milli, max_qty_milli, always_on_route, aliases, qty_precision, default_rate_paise, :now, :now
        FROM catalog_seed
        WHERE vertical = :vertical
    """)
    fun seedFromCatalog(tenantId: UUID, vertical: String, now: Instant): Int
}

@Repository
interface AppUserRepository : CrudRepository<AppUserEntity, UUID> {
    fun findByPhone(phone: String): AppUserEntity?
    fun findByFirebaseUid(firebaseUid: String): AppUserEntity?

    @Modifying
    @Query("""
        INSERT INTO app_user (id, phone, created_at, updated_at)
        VALUES (:id, :phone, :createdAt, :updatedAt)
        ON CONFLICT (phone) DO UPDATE SET updated_at = :updatedAt
    """)
    fun insertOrUpdate(id: UUID, phone: String, createdAt: Instant, updatedAt: Instant): Int
}

@Repository
interface DebtorRepository : CrudRepository<DebtorEntity, UUID> {
    fun findAllByTenantIdOrderByRouteSeqAscNameAsc(tenantId: UUID): List<DebtorEntity>
    fun findByTenantIdAndId(tenantId: UUID, id: UUID): DebtorEntity?
    fun findByPrimaryMembershipId(primaryMembershipId: UUID): DebtorEntity?
    fun findByTenantIdAndPrimaryMembershipId(tenantId: UUID, primaryMembershipId: UUID): DebtorEntity?
    fun countByTenantId(tenantId: UUID): Long

    @Query("SELECT COALESCE(MAX(route_seq), 0) FROM debtor WHERE tenant_id = :tenantId")
    fun findMaxRouteSeqByTenantId(tenantId: UUID): Int

    /** What each household owes: everything billed, less everything paid. */
    @Query("""
        SELECT d.id AS debtor_id,
               CAST(
                   (SELECT COALESCE(SUM(e.amount_paise), 0) FROM ledger_entry e
                     WHERE e.tenant_id = d.tenant_id AND e.debtor_id = d.id
                       AND e.confirm_state NOT IN ('VOIDED', 'SUPERSEDED'))
                 - (SELECT COALESCE(SUM(p.amount_paise), 0) FROM payment p
                     WHERE p.tenant_id = d.tenant_id AND p.debtor_id = d.id AND p.status = 'POSTED')
               AS BIGINT) AS balance_paise
        FROM debtor d
        WHERE d.tenant_id = :tenantId AND d.id IN (:debtorIds)
    """)
    fun findBalances(tenantId: UUID, debtorIds: Collection<UUID>): List<DebtorBalance>

    @Modifying
    @Query("UPDATE debtor SET name = :anonymizedName, address = NULL, notes = NULL, updated_at = :updatedAt WHERE tenant_id = :tenantId")
    fun anonymizeTenantDebtors(tenantId: UUID, anonymizedName: String, updatedAt: Instant): Int

    @Modifying
    @Query("""
        INSERT INTO debtor (id, tenant_id, primary_membership_id, name, route_seq, address, notes, created_at, updated_at)
        VALUES (:id, :tenantId, :primaryMembershipId, :name, :routeSeq, :address, :notes, :createdAt, :updatedAt)
    """)
    fun insert(
        id: UUID,
        tenantId: UUID,
        primaryMembershipId: UUID,
        name: String,
        routeSeq: Int,
        address: String?,
        notes: String?,
        createdAt: Instant,
        updatedAt: Instant
    ): Int
}

@Repository
interface MembershipRepository : CrudRepository<MembershipEntity, UUID> {
    fun findByTenantIdAndPhoneAndRole(tenantId: UUID, phone: String, role: String): MembershipEntity?
    fun findAllByPhone(phone: String): List<MembershipEntity>

    /** The user's own memberships and those opened with a login link that was not cancelled. */
    @Query("""
        SELECT m.* FROM membership m
        WHERE m.user_id = :userId
           OR EXISTS (SELECT 1 FROM login_link l
                       WHERE l.membership_id = m.id AND l.used_by = :userId AND l.revoked_at IS NULL)
        ORDER BY m.created_at
    """)
    fun findAllForUser(userId: UUID): List<MembershipEntity>

    @Query("SELECT used_by FROM login_link WHERE membership_id = :membershipId AND used_by IS NOT NULL AND revoked_at IS NULL")
    fun findLinkedUserIds(membershipId: UUID): List<UUID>
    fun findAllByTenantId(tenantId: UUID): List<MembershipEntity>
    fun findAllByTenantIdAndRole(tenantId: UUID, role: String): List<MembershipEntity>
    fun findAllByTenantIdAndPhoneIn(tenantId: UUID, phones: Collection<String>): List<MembershipEntity>
    fun countByTenantIdAndRole(tenantId: UUID, role: String): Long
    fun countByTenantIdAndRoleAndStatus(tenantId: UUID, role: String, status: String): Long

    @Modifying
    @Query("UPDATE membership SET user_id = :userId, updated_at = :updatedAt WHERE phone = :phone AND user_id IS NULL")
    fun attachUserIdToPhoneMemberships(userId: UUID, phone: String, updatedAt: Instant): Int

    @Modifying
    @Query("UPDATE membership SET phone = :anonymizedPhone, status = 'REVOKED', updated_at = :updatedAt WHERE tenant_id = :tenantId")
    fun anonymizeTenantMemberships(tenantId: UUID, anonymizedPhone: String, updatedAt: Instant): Int

    @Modifying
    @Query("""
        INSERT INTO membership (id, tenant_id, user_id, phone, role, status, created_at, updated_at)
        VALUES (:id, :tenantId, :userId, :phone, :role, :status, :createdAt, :updatedAt)
    """)
    fun insert(
        id: UUID,
        tenantId: UUID,
        userId: UUID?,
        phone: String?,
        role: String,
        status: String,
        createdAt: Instant,
        updatedAt: Instant
    ): Int
}

@Repository
interface LedgerEntryRepository : CrudRepository<LedgerEntryEntity, UUID> {
    fun findByTenantIdAndIdAndServiceDate(tenantId: UUID, id: UUID, serviceDate: LocalDate): LedgerEntryEntity?
    fun findByTenantIdAndClientUuidAndServiceDate(tenantId: UUID, clientUuid: UUID, serviceDate: LocalDate): LedgerEntryEntity?

    @Query("""
        SELECT * FROM ledger_entry 
        WHERE tenant_id = :tenantId 
          AND debtor_id = :debtorId 
          AND service_date = :serviceDate 
          AND confirm_state NOT IN ('VOIDED', 'SUPERSEDED')
    """)
    fun findLiveByDebtorAndDate(tenantId: UUID, debtorId: UUID, serviceDate: LocalDate): List<LedgerEntryEntity>

    @Query("""
        SELECT * FROM ledger_entry 
        WHERE tenant_id = :tenantId 
          AND debtor_id = :debtorId 
          AND item_id = :itemId
          AND service_date = :serviceDate 
          AND confirm_state NOT IN ('VOIDED', 'SUPERSEDED')
        FOR UPDATE
    """)
    fun findLiveForUpdate(tenantId: UUID, debtorId: UUID, itemId: UUID, serviceDate: LocalDate): LedgerEntryEntity?

    @Query("""
        SELECT * FROM ledger_entry
        WHERE tenant_id = :tenantId
          AND debtor_id = :debtorId
          AND service_date >= :sinceDate
        ORDER BY service_date ASC
    """)
    fun findRecentForDebtor(tenantId: UUID, debtorId: UUID, sinceDate: LocalDate): List<LedgerEntryEntity>

    @Query("""
        SELECT * FROM ledger_entry
        WHERE tenant_id = :tenantId
          AND service_date >= :sinceDate
        ORDER BY service_date ASC
    """)
    fun findRecentForTenant(tenantId: UUID, sinceDate: LocalDate): List<LedgerEntryEntity>

    fun findByTenantIdAndId(tenantId: UUID, id: UUID): LedgerEntryEntity?

    fun findAllByTenantIdAndDebtorIdOrderByServiceDateAsc(tenantId: UUID, debtorId: UUID): List<LedgerEntryEntity>

    fun findAllByTenantIdAndDebtorIdOrderByServiceDateDesc(tenantId: UUID, debtorId: UUID): List<LedgerEntryEntity>

    @Query("""
        SELECT * FROM ledger_entry
        WHERE tenant_id = :tenantId
          AND debtor_id = :debtorId
          AND confirm_state = 'PENDING_CONFIRM'
        ORDER BY service_date DESC, created_at DESC
    """)
    fun findPendingConfirmByDebtor(tenantId: UUID, debtorId: UUID): List<LedgerEntryEntity>

    @Query("""
        SELECT * FROM ledger_entry 
        WHERE tenant_id = :tenantId 
          AND service_date = :serviceDate 
          AND confirm_state NOT IN ('VOIDED', 'SUPERSEDED')
    """)
    fun findLiveByTenantAndDate(tenantId: UUID, serviceDate: LocalDate): List<LedgerEntryEntity>

    @Query("""
        SELECT * FROM ledger_entry
        WHERE tenant_id = :tenantId
          AND debtor_id = :debtorId
          AND service_date >= :startDate
          AND service_date <= :endDate
          AND confirm_state NOT IN ('VOIDED', 'SUPERSEDED')
        ORDER BY service_date ASC, created_at ASC
    """)
    fun findDebtorEntriesBetween(
        tenantId: UUID,
        debtorId: UUID,
        startDate: LocalDate,
        endDate: LocalDate
    ): List<LedgerEntryEntity>

    @Query("""
        SELECT COALESCE(SUM(amount_paise), 0) FROM ledger_entry
        WHERE tenant_id = :tenantId
          AND debtor_id = :debtorId
          AND service_date < :beforeDate
          AND confirm_state NOT IN ('VOIDED', 'SUPERSEDED')
    """)
    fun sumBilledBefore(
        tenantId: UUID,
        debtorId: UUID,
        beforeDate: LocalDate
    ): Long

    @Query("""
        SELECT * FROM ledger_entry
        WHERE tenant_id = :tenantId
          AND service_date >= :startDate
          AND service_date <= :endDate
          AND confirm_state NOT IN ('VOIDED', 'SUPERSEDED')
        ORDER BY service_date ASC
    """)
    fun findTenantEntriesBetween(
        tenantId: UUID,
        startDate: LocalDate,
        endDate: LocalDate
    ): List<LedgerEntryEntity>

    @Query("""
        SELECT COALESCE(SUM(amount_paise), 0) FROM ledger_entry
        WHERE tenant_id = :tenantId
          AND service_date < :beforeDate
          AND confirm_state NOT IN ('VOIDED', 'SUPERSEDED')
    """)
    fun sumTenantBilledBefore(
        tenantId: UUID,
        beforeDate: LocalDate
    ): Long

    @Query("""
        SELECT * FROM ledger_entry
        WHERE confirm_state = 'PENDING_CONFIRM'
          AND auto_confirm_at <= :asOf
        ORDER BY auto_confirm_at ASC
        LIMIT :limit
        FOR UPDATE SKIP LOCKED
    """)
    fun findPendingAutoConfirm(asOf: Instant, limit: Int): List<LedgerEntryEntity>

    @Query("""
        SELECT * FROM ledger_entry
        WHERE confirm_state IN ('CONFIRMED', 'AUTO_CONFIRMED', 'DISPUTED')
          AND dispute_until <= :asOf
        ORDER BY dispute_until ASC
        LIMIT :limit
        FOR UPDATE SKIP LOCKED
    """)
    fun findPendingLock(asOf: Instant, limit: Int): List<LedgerEntryEntity>

    @Modifying
    @Query("""
        UPDATE ledger_entry
        SET confirm_state = 'VOIDED',
            row_version = row_version + 1,
            updated_at = :updatedAt
        WHERE tenant_id = :tenantId
          AND debtor_id = :debtorId
          AND confirm_state NOT IN ('VOIDED', 'SUPERSEDED')
    """)
    fun voidAllForDebtor(tenantId: UUID, debtorId: UUID, updatedAt: Instant): Int

    @Modifying
    @Query("""
        UPDATE ledger_entry
        SET confirm_state = 'AUTO_CONFIRMED',
            confirmed_via = 'AUTO',
            row_version = row_version + 1,
            updated_at = :updatedAt
        WHERE id = :id
          AND service_date = :serviceDate
          AND confirm_state = 'PENDING_CONFIRM'
    """)
    fun autoConfirmEntry(id: UUID, serviceDate: LocalDate, updatedAt: Instant): Int

    @Modifying
    @Query("""
        UPDATE ledger_entry
        SET confirm_state = 'LOCKED',
            row_version = row_version + 1,
            updated_at = :updatedAt
        WHERE id = :id
          AND service_date = :serviceDate
          AND confirm_state IN ('CONFIRMED', 'AUTO_CONFIRMED', 'DISPUTED')
    """)
    fun lockEntry(id: UUID, serviceDate: LocalDate, updatedAt: Instant): Int
}


@Repository
interface PaymentRepository : CrudRepository<PaymentEntity, UUID> {
    fun findByTenantIdAndId(tenantId: UUID, id: UUID): PaymentEntity?
    fun findByTenantIdAndIdempotencyKey(tenantId: UUID, idempotencyKey: String): PaymentEntity?
    fun findByTenantIdAndClientUuid(tenantId: UUID, clientUuid: UUID): PaymentEntity?
    fun findByTenantIdAndDebtorId(tenantId: UUID, debtorId: UUID): List<PaymentEntity>
    fun findAllByTenantIdOrderByPostedAtDesc(tenantId: UUID): List<PaymentEntity>
    fun findByGatewayLinkId(gatewayLinkId: String): PaymentEntity?
    fun findByTenantIdAndGatewayPaymentId(tenantId: UUID, gatewayPaymentId: String): PaymentEntity?

    @Query("""
        SELECT COALESCE(SUM(amount_paise), 0) FROM payment
        WHERE tenant_id = :tenantId
          AND debtor_id = :debtorId
          AND status = 'POSTED'
    """)
    fun sumPostedByDebtor(tenantId: UUID, debtorId: UUID): Long

    @Query("""
        SELECT * FROM payment
        WHERE tenant_id = :tenantId
          AND debtor_id = :debtorId
          AND status = 'POSTED'
          AND posted_at >= :startTime
          AND posted_at <= :endTime
        ORDER BY posted_at ASC
    """)
    fun findDebtorPaymentsBetween(
        tenantId: UUID,
        debtorId: UUID,
        startTime: Instant,
        endTime: Instant
    ): List<PaymentEntity>

    @Query("""
        SELECT COALESCE(SUM(amount_paise), 0) FROM payment
        WHERE tenant_id = :tenantId
          AND debtor_id = :debtorId
          AND status = 'POSTED'
          AND posted_at < :beforeTime
    """)
    fun sumPostedBefore(
        tenantId: UUID,
        debtorId: UUID,
        beforeTime: Instant
    ): Long

    @Query("""
        SELECT * FROM payment
        WHERE tenant_id = :tenantId
          AND status = 'POSTED'
          AND posted_at >= :startTime
          AND posted_at <= :endTime
        ORDER BY posted_at ASC
    """)
    fun findTenantPaymentsBetween(
        tenantId: UUID,
        startTime: Instant,
        endTime: Instant
    ): List<PaymentEntity>

    @Query("""
        SELECT COALESCE(SUM(amount_paise), 0) FROM payment
        WHERE tenant_id = :tenantId
          AND status = 'POSTED'
          AND posted_at < :beforeTime
    """)
    fun sumTenantPostedBefore(
        tenantId: UUID,
        beforeTime: Instant
    ): Long
}


@Repository
interface DeviceSessionRepository : CrudRepository<DeviceSessionEntity, UUID> {
    fun findByRefreshTokenHash(refreshTokenHash: String): DeviceSessionEntity?
    fun findAllByFamilyId(familyId: UUID): List<DeviceSessionEntity>
    fun existsByDeviceIdAndStatusNot(deviceId: String, status: String): Boolean

    @Modifying
    @Query("""
        INSERT INTO device_session (id, user_id, device_id, family_id, refresh_token_hash, status, expires_at, created_at, updated_at)
        VALUES (:id, :userId, :deviceId, :familyId, :refreshTokenHash, :status, :expiresAt, :createdAt, :updatedAt)
    """)
    fun insert(
        id: UUID,
        userId: UUID,
        deviceId: String,
        familyId: UUID,
        refreshTokenHash: String,
        status: String,
        expiresAt: Instant,
        createdAt: Instant,
        updatedAt: Instant
    ): Int

    @Modifying
    @Query("UPDATE device_session SET status = :status, updated_at = :updatedAt WHERE id = :id")
    fun updateStatus(id: UUID, status: String, updatedAt: Instant): Int

    @Modifying
    @Query("UPDATE device_session SET status = 'REVOKED', updated_at = :updatedAt WHERE family_id = :familyId")
    fun revokeFamily(familyId: UUID, updatedAt: Instant): Int
}

@Repository
interface PlanRepository : CrudRepository<PlanEntity, String>

@Repository
interface SubscriptionRepository : CrudRepository<SubscriptionEntity, UUID> {
    fun findByTenantId(tenantId: UUID): SubscriptionEntity?
    fun findByRazorpaySubId(razorpaySubId: String): SubscriptionEntity?

    @Modifying
    @Query("""
        INSERT INTO subscription (id, tenant_id, plan_id, status, trial_ends_at, current_period_ends_at, razorpay_sub_id, created_at, updated_at)
        VALUES (:id, :tenantId, :planId, :status, :trialEndsAt, :currentPeriodEndsAt, :razorpaySubId, :createdAt, :updatedAt)
    """)
    fun insert(
        id: UUID,
        tenantId: UUID,
        planId: String,
        status: String,
        trialEndsAt: Instant?,
        currentPeriodEndsAt: Instant,
        razorpaySubId: String?,
        createdAt: Instant,
        updatedAt: Instant
    ): Int
}

@Repository
interface GatewayEventRepository : CrudRepository<GatewayEventEntity, UUID> {
    fun findByGatewayAndEventId(gateway: String, eventId: String): GatewayEventEntity?
}

@Repository
interface AuditEventRepository : CrudRepository<AuditEventEntity, UUID> {
    fun findAllByTenantIdOrderByCreatedAtDesc(tenantId: UUID): List<AuditEventEntity>

    @Modifying
    @Query("""
        INSERT INTO audit_event (id, tenant_id, actor_user_id, actor_role, action, entity_type, entity_id, details, created_at)
        VALUES (:id, :tenantId, :actorUserId, :actorRole, :action, :entityType, :entityId, cast(:details as jsonb), :createdAt)
    """)
    fun insert(
        id: UUID,
        tenantId: UUID,
        actorUserId: UUID,
        actorRole: String,
        action: String,
        entityType: String,
        entityId: UUID,
        details: String?,
        createdAt: Instant
    ): Int
}

@Repository
interface DebtorItemRepository : CrudRepository<DebtorItemEntity, UUID> {
    fun findAllByTenantIdAndDebtorId(tenantId: UUID, debtorId: UUID): List<DebtorItemEntity>
    fun findByTenantIdAndDebtorIdAndItemId(tenantId: UUID, debtorId: UUID, itemId: UUID): DebtorItemEntity?
    fun findAllByTenantId(tenantId: UUID): List<DebtorItemEntity>

    @Modifying
    @Query("""
        INSERT INTO debtor_item (id, tenant_id, debtor_id, item_id, default_qty_milli, rate_paise, created_at, updated_at)
        VALUES (:id, :tenantId, :debtorId, :itemId, :defaultQtyMilli, :ratePaise, :createdAt, :updatedAt)
        ON CONFLICT (tenant_id, debtor_id, item_id) DO UPDATE
        SET default_qty_milli = EXCLUDED.default_qty_milli,
            rate_paise = EXCLUDED.rate_paise,
            updated_at = EXCLUDED.updated_at
    """)
    fun insertOrUpdate(
        id: UUID,
        tenantId: UUID,
        debtorId: UUID,
        itemId: UUID,
        defaultQtyMilli: Long,
        ratePaise: Long,
        createdAt: Instant,
        updatedAt: Instant
    ): Int
}

@Repository
class MutationAckRepository(
    operations: NamedParameterJdbcOperations
) {
    private val jdbcClient = JdbcClient.create(operations)
    fun upsertAckOnConflict(
        tenantId: UUID,
        clientUuid: UUID,
        mutationType: String,
        serviceDate: LocalDate?,
        payloadHash: String,
        result: String,
        serverId: UUID?,
        createdAt: Instant
    ): MutationAckEntity {
        val sql = """
            INSERT INTO mutation_ack (tenant_id, client_uuid, mutation_type, service_date, payload_hash, result, server_id, created_at)
            VALUES (:tenantId, :clientUuid, :mutationType, :serviceDate, :payloadHash, :result, :serverId, :createdAt)
            ON CONFLICT (tenant_id, client_uuid)
              DO UPDATE SET client_uuid = mutation_ack.client_uuid
            RETURNING tenant_id, client_uuid, mutation_type, service_date, payload_hash, result, server_id, created_at
        """
        return jdbcClient.sql(sql)
            .param("tenantId", tenantId)
            .param("clientUuid", clientUuid)
            .param("mutationType", mutationType)
            .param("serviceDate", serviceDate)
            .param("payloadHash", payloadHash)
            .param("result", result)
            .param("serverId", serverId)
            .param("createdAt", Timestamp.from(createdAt)) // the driver cannot bind an Instant
            .query { rs, _ ->
                MutationAckEntity(
                    tenantId = rs.getObject("tenant_id", UUID::class.java),
                    clientUuid = rs.getObject("client_uuid", UUID::class.java),
                    mutationType = rs.getString("mutation_type"),
                    serviceDate = rs.getObject("service_date", LocalDate::class.java),
                    payloadHash = rs.getString("payload_hash"),
                    result = rs.getString("result"),
                    serverId = rs.getObject("server_id", UUID::class.java),
                    createdAt = rs.getTimestamp("created_at").toInstant()
                )
            }
            .single()
    }

    fun updateResult(
        tenantId: UUID,
        clientUuid: UUID,
        result: String,
        serverId: UUID? = null
    ): Int {
        val sql = """
            UPDATE mutation_ack 
            SET result = :result, server_id = :serverId 
            WHERE tenant_id = :tenantId AND client_uuid = :clientUuid
        """
        return jdbcClient.sql(sql)
            .param("result", result)
            .param("serverId", serverId)
            .param("tenantId", tenantId)
            .param("clientUuid", clientUuid)
            .update()
    }

    fun findByTenantIdAndClientUuid(tenantId: UUID, clientUuid: UUID): MutationAckEntity? {
        val sql = """
            SELECT tenant_id, client_uuid, mutation_type, service_date, payload_hash, result, server_id, created_at
            FROM mutation_ack
            WHERE tenant_id = :tenantId AND client_uuid = :clientUuid
        """
        return jdbcClient.sql(sql)
            .param("tenantId", tenantId)
            .param("clientUuid", clientUuid)
            .query { rs, _ ->
                MutationAckEntity(
                    tenantId = rs.getObject("tenant_id", UUID::class.java),
                    clientUuid = rs.getObject("client_uuid", UUID::class.java),
                    mutationType = rs.getString("mutation_type"),
                    serviceDate = rs.getObject("service_date", LocalDate::class.java),
                    payloadHash = rs.getString("payload_hash"),
                    result = rs.getString("result"),
                    serverId = rs.getObject("server_id", UUID::class.java),
                    createdAt = rs.getTimestamp("created_at").toInstant()
                )
            }
            .optional()
            .orElse(null)
    }
}

@Repository
class SyncEventRepository(
    operations: NamedParameterJdbcOperations
) {
    private val jdbcClient = JdbcClient.create(operations)
    fun insertSyncEvent(
        tenantId: UUID,
        rev: Long,
        debtorId: UUID?,
        visibility: String,
        op: String,
        rowPk: UUID,
        payload: String,
        createdAt: Instant
    ): Int {
        // Invariant (§24): TENANT events reach every household, so they must not carry a debtor
        require(visibility != "TENANT" || debtorId == null) { "TENANT visibility event must not contain a debtor_id" }
        val sql = """
            INSERT INTO sync_event (tenant_id, rev, debtor_id, visibility, op, row_pk, payload, created_at)
            VALUES (:tenantId, :rev, :debtorId, :visibility, :op, :rowPk, :payload::jsonb, :createdAt)
        """
        return jdbcClient.sql(sql)
            .param("tenantId", tenantId)
            .param("rev", rev)
            .param("debtorId", debtorId)
            .param("visibility", visibility)
            .param("op", op)
            .param("rowPk", rowPk)
            .param("payload", payload)
            .param("createdAt", Timestamp.from(createdAt)) // the driver cannot bind an Instant
            .update()
    }

    fun pullEventsForTenant(
        tenantId: UUID,
        sinceRev: Long,
        limit: Int = 500
    ): List<SyncEventEntity> {
        val sql = """
            SELECT tenant_id, rev, debtor_id, visibility, op, row_pk, payload::text, created_at
            FROM sync_event
            WHERE tenant_id = :tenantId AND rev > :sinceRev
            ORDER BY rev ASC
            LIMIT :limit
        """
        return jdbcClient.sql(sql)
            .param("tenantId", tenantId)
            .param("sinceRev", sinceRev)
            .param("limit", limit)
            .query { rs, _ ->
                SyncEventEntity(
                    tenantId = rs.getObject("tenant_id", UUID::class.java),
                    rev = rs.getLong("rev"),
                    debtorId = rs.getObject("debtor_id", UUID::class.java),
                    visibility = rs.getString("visibility"),
                    op = rs.getString("op"),
                    rowPk = rs.getObject("row_pk", UUID::class.java),
                    payload = rs.getString("payload"),
                    createdAt = rs.getTimestamp("created_at").toInstant()
                )
            }
            .list()
    }

    fun pullEventsForHousehold(
        tenantId: UUID,
        debtorId: UUID,
        sinceRev: Long,
        limit: Int = 500
    ): List<SyncEventEntity> {
        val sql = """
            SELECT tenant_id, rev, debtor_id, visibility, op, row_pk, payload::text, created_at
            FROM sync_event
            WHERE tenant_id = :tenantId 
              AND (visibility = 'TENANT' OR (visibility = 'DEBTOR' AND debtor_id = :debtorId))
              AND rev > :sinceRev
            ORDER BY rev ASC
            LIMIT :limit
        """
        return jdbcClient.sql(sql)
            .param("tenantId", tenantId)
            .param("debtorId", debtorId)
            .param("sinceRev", sinceRev)
            .param("limit", limit)
            .query { rs, _ ->
                SyncEventEntity(
                    tenantId = rs.getObject("tenant_id", UUID::class.java),
                    rev = rs.getLong("rev"),
                    debtorId = rs.getObject("debtor_id", UUID::class.java),
                    visibility = rs.getString("visibility"),
                    op = rs.getString("op"),
                    rowPk = rs.getObject("row_pk", UUID::class.java),
                    payload = rs.getString("payload"),
                    createdAt = rs.getTimestamp("created_at").toInstant()
                )
            }
            .list()
    }
}

@Repository
interface IntentRepository : CrudRepository<IntentEntity, UUID> {
    fun findByTenantIdAndDebtorIdAndItemIdAndServiceDate(
        tenantId: UUID,
        debtorId: UUID,
        itemId: UUID,
        serviceDate: LocalDate
    ): IntentEntity?

    fun findAllByTenantIdAndDebtorIdAndServiceDateBetween(
        tenantId: UUID,
        debtorId: UUID,
        fromDate: LocalDate,
        toDate: LocalDate
    ): List<IntentEntity>

    fun findAllByTenantIdAndDebtorId(tenantId: UUID, debtorId: UUID): List<IntentEntity>
    fun findAllByTenantIdAndServiceDate(tenantId: UUID, serviceDate: LocalDate): List<IntentEntity>
    fun findAllByTenantIdAndServiceDateGreaterThanEqual(tenantId: UUID, serviceDate: LocalDate): List<IntentEntity>
}

@Repository
interface SkipWindowRepository : CrudRepository<SkipWindowEntity, UUID> {
    fun findAllByTenantIdAndDebtorId(tenantId: UUID, debtorId: UUID): List<SkipWindowEntity>
    fun findAllByTenantIdAndToDateGreaterThanEqual(tenantId: UUID, date: LocalDate): List<SkipWindowEntity>

    @Query("""
        SELECT * FROM skip_window 
        WHERE tenant_id = :tenantId 
          AND debtor_id = :debtorId 
          AND from_date <= :serviceDate 
          AND to_date >= :serviceDate 
        LIMIT 1
    """)
    fun findActiveSkip(tenantId: UUID, debtorId: UUID, serviceDate: LocalDate): SkipWindowEntity?

    @Query("""
        SELECT * FROM skip_window 
        WHERE tenant_id = :tenantId 
          AND from_date <= :serviceDate 
          AND to_date >= :serviceDate
    """)
    fun findAllActiveSkipsForDate(tenantId: UUID, serviceDate: LocalDate): List<SkipWindowEntity>

    fun findByTenantIdAndId(tenantId: UUID, id: UUID): SkipWindowEntity?
}

@Repository
interface UserDeviceTokenRepository : CrudRepository<UserDeviceTokenEntity, UUID> {
    fun findByUserIdAndDeviceId(userId: UUID, deviceId: String): UserDeviceTokenEntity?
    fun findAllByUserId(userId: UUID): List<UserDeviceTokenEntity>
    fun findAllByUserIdIn(userIds: Collection<UUID>): List<UserDeviceTokenEntity>

    @Modifying
    @Query("DELETE FROM user_device_token WHERE user_id = :userId AND device_id = :deviceId")
    fun deleteByUserIdAndDeviceId(userId: UUID, deviceId: String): Int

    @Modifying
    @Query("DELETE FROM user_device_token WHERE fcm_token = :fcmToken")
    fun deleteByFcmToken(fcmToken: String): Int
}

@Repository
interface LoginLinkRepository : CrudRepository<LoginLinkEntity, UUID> {
    fun findByTokenHash(tokenHash: String): LoginLinkEntity?

    /** Uses the link up. Returns 0 if it was used, cancelled or expired, so two phones cannot both win. */
    @Modifying
    @Query("""
        UPDATE login_link SET used_by = :userId, used_device_id = :deviceId, used_at = :now
        WHERE token_hash = :tokenHash AND used_by IS NULL AND revoked_at IS NULL AND expires_at > :now
    """)
    fun claim(tokenHash: String, userId: UUID, deviceId: String?, now: Instant): Int

    @Modifying
    @Query("UPDATE login_link SET revoked_at = :now WHERE membership_id = :membershipId AND used_by IS NULL AND revoked_at IS NULL")
    fun revokeUnused(membershipId: UUID, now: Instant): Int

    @Modifying
    @Query("UPDATE login_link SET revoked_at = :now WHERE membership_id = :membershipId AND revoked_at IS NULL")
    fun revokeAll(membershipId: UUID, now: Instant): Int
}
