package `in`.saajhakhata.persist.repository

import `in`.saajhakhata.domain.id.UuidV7
import `in`.saajhakhata.persist.config.PersistJdbcConfig
import `in`.saajhakhata.persist.entity.AuditEventEntity
import `in`.saajhakhata.persist.entity.GatewayEventEntity
import `in`.saajhakhata.persist.entity.LedgerEntryEntity
import `in`.saajhakhata.persist.entity.PaymentEntity
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Properties
import java.util.UUID
import javax.sql.DataSource
import org.assertj.core.api.Assertions.assertThat
import org.flywaydb.core.Flyway
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcOperations
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate
import org.springframework.jdbc.datasource.DataSourceTransactionManager
import org.springframework.jdbc.datasource.DriverManagerDataSource
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig
import org.springframework.transaction.PlatformTransactionManager
import org.testcontainers.containers.PostgreSQLContainer

/**
 * Writes through the real repositories into a real, migrated Postgres.
 * The API tests mock every repository, so they cannot catch SQL or mapping errors.
 */
@SpringJUnitConfig(RealDatabaseWriteTest.Db::class)
class RealDatabaseWriteTest {

    @Configuration
    @Import(PersistJdbcConfig::class, SyncEventRepository::class, MutationAckRepository::class)
    class Db {
        @Bean(initMethod = "start", destroyMethod = "stop")
        fun postgres() = PostgreSQLContainer("postgres:16-alpine")

        @Bean
        fun dataSource(postgres: PostgreSQLContainer<*>): DataSource {
            val ds = DriverManagerDataSource(postgres.jdbcUrl, postgres.username, postgres.password)
            // Same setting as spring.datasource.hikari.data-source-properties in application.yml
            ds.connectionProperties = Properties().apply { setProperty("stringtype", "unspecified") }
            Flyway.configure().dataSource(ds).load().migrate()
            return ds
        }

        @Bean
        fun jdbc(ds: DataSource): NamedParameterJdbcOperations = NamedParameterJdbcTemplate(ds)

        @Bean
        fun transactionManager(ds: DataSource): PlatformTransactionManager = DataSourceTransactionManager(ds)
    }

    @Autowired private lateinit var tenants: TenantRepository
    @Autowired private lateinit var memberships: MembershipRepository
    @Autowired private lateinit var debtors: DebtorRepository
    @Autowired private lateinit var ledger: LedgerEntryRepository
    @Autowired private lateinit var payments: PaymentRepository
    @Autowired private lateinit var gatewayEvents: GatewayEventRepository
    @Autowired private lateinit var syncEvents: SyncEventRepository
    @Autowired private lateinit var acks: MutationAckRepository
    @Autowired private lateinit var audits: AuditEventRepository

    private val now: Instant = Instant.now().truncatedTo(ChronoUnit.MILLIS)
    private val tenantId = UuidV7.newId()
    private val debtorId = UuidV7.newId()

    @BeforeEach
    fun seed() {
        val membershipId = UuidV7.newId()
        tenants.insert(tenantId, "Test Dairy", "milk", 0, true, "ACTIVE", null, null, now, now)
        memberships.insert(membershipId, tenantId, null, "+919876500001", "HOUSEHOLD", "ACTIVE", now, now)
        debtors.insert(debtorId, tenantId, membershipId, "Meena", 1, null, null, now, now)
    }

    @Test
    fun `a new delivery is saved`() {
        val entry = LedgerEntryEntity(
            id = UuidV7.newId(), tenantId = tenantId, debtorId = debtorId, itemId = UuidV7.newId(),
            serviceDate = LocalDate.of(2026, 12, 23), qtyMilli = 1500, ratePaise = 6000, amountPaise = 9000,
            confirmState = "PENDING_CONFIRM", autoConfirmAt = now, disputeUntil = now,
            recorderUserId = UuidV7.newId(), recorderRole = "OWNER", clientUuid = UUID.randomUUID(),
            createdAt = now, updatedAt = now
        )
        ledger.save(entry)
        assertThat(ledger.findById(entry.id)).contains(entry)

        // Updating the same row must still work
        ledger.save(entry.copy(confirmState = "CONFIRMED", rowVersion = 2))
        assertThat(ledger.findById(entry.id).get().confirmState).isEqualTo("CONFIRMED")
    }

    @Test
    fun `a new cash payment is saved`() {
        val payment = PaymentEntity(
            id = UuidV7.newId(), tenantId = tenantId, debtorId = debtorId, amountPaise = 100_000,
            status = "POSTED", method = "CASH", createdAt = now, updatedAt = now
        )
        payments.save(payment)
        assertThat(payments.findById(payment.id)).contains(payment)
    }

    @Test
    fun `a new Razorpay event is saved`() {
        val event = GatewayEventEntity(
            id = UuidV7.newId(), gateway = "razorpay", eventType = "payment_link.paid",
            eventId = "evt_${UUID.randomUUID()}", payload = "{}", createdAt = now
        )
        gatewayEvents.save(event)
        assertThat(gatewayEvents.findByGatewayAndEventId("razorpay", event.eventId)).isNotNull
    }

    @Test
    fun `an audit row is saved`() {
        val audit = AuditEventEntity(
            id = UuidV7.newId(), tenantId = tenantId, actorUserId = UuidV7.newId(), actorRole = "OWNER",
            action = "HELPER_INVITED", entityType = "MEMBERSHIP", entityId = UuidV7.newId(),
            details = "{}", createdAt = now
        )
        audits.save(audit)
        assertThat(audits.findById(audit.id)).isPresent
    }

    @Test
    fun `a repeated phone upload is recognised by its first acknowledgement`() {
        val clientUuid = UUID.randomUUID()
        val first = UuidV7.newId()
        acks.upsertAckOnConflict(tenantId, clientUuid, "ACTUAL", LocalDate.of(2026, 12, 23), "hash", "APPLIED", first, now)
        val again = acks.upsertAckOnConflict(tenantId, clientUuid, "ACTUAL", LocalDate.of(2026, 12, 23), "hash", "APPLIED", UuidV7.newId(), now)
        assertThat(again.serverId).isEqualTo(first)
    }

    @Test
    fun `the sync counter goes up by one`() {
        assertThat(tenants.incrementSyncRev(tenantId)).isEqualTo(1)
        assertThat(tenants.incrementSyncRev(tenantId)).isEqualTo(2)
    }

    @Test
    fun `a sync event is written and read back by its household only`() {
        syncEvents.insertSyncEvent(tenantId, 1, debtorId, "DEBTOR", "ACTUAL_POSTED", UuidV7.newId(), "{}", now)
        assertThat(syncEvents.pullEventsForHousehold(tenantId, debtorId, 0)).hasSize(1)
        assertThat(syncEvents.pullEventsForHousehold(tenantId, UuidV7.newId(), 0)).isEmpty()
    }
}
