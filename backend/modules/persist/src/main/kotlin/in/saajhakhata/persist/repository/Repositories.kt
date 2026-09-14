package `in`.saajhakhata.persist.repository

import `in`.saajhakhata.persist.entity.AppUserEntity
import `in`.saajhakhata.persist.entity.AuditEventEntity
import `in`.saajhakhata.persist.entity.DebtorEntity
import `in`.saajhakhata.persist.entity.DebtorItemEntity
import `in`.saajhakhata.persist.entity.DeviceSessionEntity
import `in`.saajhakhata.persist.entity.IntentEntity
import `in`.saajhakhata.persist.entity.ItemEntity
import `in`.saajhakhata.persist.entity.LedgerEntryEntity
import `in`.saajhakhata.persist.entity.MembershipEntity
import `in`.saajhakhata.persist.entity.MutationAckEntity
import `in`.saajhakhata.persist.entity.PaymentEntity
import `in`.saajhakhata.persist.entity.PlanEntity
import `in`.saajhakhata.persist.entity.SkipWindowEntity
import `in`.saajhakhata.persist.entity.SubscriptionEntity
import `in`.saajhakhata.persist.entity.SyncEventEntity
import `in`.saajhakhata.persist.entity.TenantEntity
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
    @Modifying
    @Query("UPDATE tenant SET sync_rev = sync_rev + 1 WHERE id = :tenantId RETURNING sync_rev")
    fun incrementSyncRev(tenantId: UUID): Long

    fun findAllByStatusAndTombstoneUntilLessThanEqual(status: String, asOf: Instant): List<TenantEntity>
}

@Repository
interface ItemRepository : CrudRepository<ItemEntity, UUID> {
    fun findAllByTenantId(tenantId: UUID): List<ItemEntity>
    fun findByTenantIdAndSku(tenantId: UUID, sku: String): ItemEntity?
    fun findByTenantIdAndId(tenantId: UUID, id: UUID): ItemEntity?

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

    @Modifying
    @Query("UPDATE debtor SET name = :anonymizedName, address = NULL, notes = NULL, updated_at = :updatedAt WHERE tenant_id = :tenantId")
    fun anonymizeTenantDebtors(tenantId: UUID, anonymizedName: String, updatedAt: Instant): Int
}

@Repository
interface MembershipRepository : CrudRepository<MembershipEntity, UUID> {
    fun findByTenantIdAndPhoneAndRole(tenantId: UUID, phone: String, role: String): MembershipEntity?
    fun findAllByPhone(phone: String): List<MembershipEntity>
    fun findAllByTenantId(tenantId: UUID): List<MembershipEntity>
    fun findAllByTenantIdAndPhoneIn(tenantId: UUID, phones: Collection<String>): List<MembershipEntity>
    fun countByTenantIdAndRole(tenantId: UUID, role: String): Long

    @Modifying
    @Query("UPDATE membership SET user_id = :userId, updated_at = :updatedAt WHERE phone = :phone AND user_id IS NULL")
    fun attachUserIdToPhoneMemberships(userId: UUID, phone: String, updatedAt: Instant): Int

    @Modifying
    @Query("UPDATE membership SET phone = :anonymizedPhone, status = 'REVOKED', updated_at = :updatedAt WHERE tenant_id = :tenantId")
    fun anonymizeTenantMemberships(tenantId: UUID, anonymizedPhone: String, updatedAt: Instant): Int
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
          AND service_date = :serviceDate 
          AND confirm_state NOT IN ('VOIDED', 'SUPERSEDED')
    """)
    fun findLiveByTenantAndDate(tenantId: UUID, serviceDate: LocalDate): List<LedgerEntryEntity>
}

@Repository
interface PaymentRepository : CrudRepository<PaymentEntity, UUID> {
    fun findByTenantIdAndId(tenantId: UUID, id: UUID): PaymentEntity?
    fun findByTenantIdAndIdempotencyKey(tenantId: UUID, idempotencyKey: String): PaymentEntity?
    fun findByTenantIdAndDebtorId(tenantId: UUID, debtorId: UUID): List<PaymentEntity>
}

@Repository
interface DeviceSessionRepository : CrudRepository<DeviceSessionEntity, UUID> {
    fun findByRefreshTokenHash(refreshTokenHash: String): DeviceSessionEntity?
    fun findAllByFamilyId(familyId: UUID): List<DeviceSessionEntity>
    fun existsByDeviceIdAndStatusNot(deviceId: String, status: String): Boolean

    @Modifying
    @Query("UPDATE device_session SET status = 'REVOKED', updated_at = :updatedAt WHERE family_id = :familyId")
    fun revokeFamily(familyId: UUID, updatedAt: Instant): Int
}

@Repository
interface PlanRepository : CrudRepository<PlanEntity, String>

@Repository
interface SubscriptionRepository : CrudRepository<SubscriptionEntity, UUID> {
    fun findByTenantId(tenantId: UUID): SubscriptionEntity?
}

@Repository
interface AuditEventRepository : CrudRepository<AuditEventEntity, UUID> {
    fun findAllByTenantIdOrderByCreatedAtDesc(tenantId: UUID): List<AuditEventEntity>
}

@Repository
interface DebtorItemRepository : CrudRepository<DebtorItemEntity, UUID> {
    fun findAllByTenantIdAndDebtorId(tenantId: UUID, debtorId: UUID): List<DebtorItemEntity>
    fun findByTenantIdAndDebtorIdAndItemId(tenantId: UUID, debtorId: UUID, itemId: UUID): DebtorItemEntity?
    fun findAllByTenantId(tenantId: UUID): List<DebtorItemEntity>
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
            .param("createdAt", createdAt)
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
            .param("createdAt", createdAt)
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
}

@Repository
interface SkipWindowRepository : CrudRepository<SkipWindowEntity, UUID> {
    fun findAllByTenantIdAndDebtorId(tenantId: UUID, debtorId: UUID): List<SkipWindowEntity>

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



