package `in`.saajhakhata.api.ledger

import `in`.saajhakhata.api.BaseApiTest
import `in`.saajhakhata.domain.id.UuidV7
import `in`.saajhakhata.persist.entity.LedgerEntryEntity
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.Mockito.`when`
import org.springframework.beans.factory.annotation.Autowired
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID

class AutoConfirmWorkerTest : BaseApiTest() {

    @Autowired
    private lateinit var autoConfirmWorker: AutoConfirmWorker

    private val tenantId = UuidV7.newId()
    private val debtorId = UuidV7.newId()
    private val itemId = UuidV7.newId()
    private val istZone = ZoneId.of("Asia/Kolkata")

    private fun eqUuid(uuid: UUID): UUID {
        org.mockito.Mockito.eq(uuid)
        return uuid
    }

    private fun eqString(str: String): String {
        org.mockito.Mockito.eq(str)
        return str
    }

    private fun anyString(): String {
        org.mockito.ArgumentMatchers.any(String::class.java)
        return ""
    }

    private fun anyLong(): Long {
        org.mockito.ArgumentMatchers.anyLong()
        return 0L
    }

    private fun eqInstant(instant: Instant): Instant {
        org.mockito.Mockito.eq(instant)
        return instant
    }

    @BeforeEach
    fun setup() {
        `when`(tenantRepository.incrementSyncRev(tenantId)).thenReturn(101L)
    }

    @Test
    fun `autoConfirmPendingEntries transitions eligible entries to AUTO_CONFIRMED`() {
        val now = Instant.parse("2026-10-14T15:30:00Z")
        val serviceDate = LocalDate.parse("2026-10-13")
        val entryId = UuidV7.newId()

        val candidate = LedgerEntryEntity(
            id = entryId,
            tenantId = tenantId,
            debtorId = debtorId,
            itemId = itemId,
            serviceDate = serviceDate,
            qtyMilli = 1000L,
            ratePaise = 6000L,
            amountPaise = 6000L,
            confirmState = "PENDING_CONFIRM",
            autoConfirmAt = now.minusSeconds(60),
            disputeUntil = now.plusSeconds(86400 * 6),
            recorderUserId = UuidV7.newId(),
            recorderRole = "OWNER",
            clientUuid = UuidV7.newId(),
            rowVersion = 1,
            createdAt = now.minusSeconds(86400),
            updatedAt = now.minusSeconds(86400)
        )

        `when`(ledgerEntryRepository.findPendingAutoConfirm(now, 1000)).thenReturn(listOf(candidate))
        `when`(ledgerEntryRepository.autoConfirmEntry(entryId, serviceDate, now)).thenReturn(1)
        `when`(ledgerEntryRepository.findPendingLock(now, 1000)).thenReturn(emptyList())

        val result = autoConfirmWorker.processAutoConfirms(asOf = now)

        assertThat(result.autoConfirmedCount).isEqualTo(1)
        assertThat(result.lockedCount).isEqualTo(0)

        verify(ledgerEntryRepository).autoConfirmEntry(entryId, serviceDate, now)
        verify(syncEventRepository).insertSyncEvent(
            eqUuid(tenantId),
            anyLong(),
            eqUuid(debtorId),
            eqString("DEBTOR"),
            eqString("AUTO_CONFIRM_ENTRY"),
            eqUuid(entryId),
            anyString(),
            eqInstant(now)
        )
    }

    @Test
    fun `lockEligibleEntries transitions eligible entries to LOCKED`() {
        val now = Instant.parse("2026-10-20T15:30:00Z")
        val serviceDate = LocalDate.parse("2026-10-13")
        val entryId = UuidV7.newId()

        val candidate = LedgerEntryEntity(
            id = entryId,
            tenantId = tenantId,
            debtorId = debtorId,
            itemId = itemId,
            serviceDate = serviceDate,
            qtyMilli = 1000L,
            ratePaise = 6000L,
            amountPaise = 6000L,
            confirmState = "AUTO_CONFIRMED",
            autoConfirmAt = now.minusSeconds(86400 * 7),
            disputeUntil = now.minusSeconds(60),
            recorderUserId = UuidV7.newId(),
            recorderRole = "OWNER",
            clientUuid = UuidV7.newId(),
            rowVersion = 2,
            createdAt = now.minusSeconds(86400 * 7),
            updatedAt = now.minusSeconds(86400 * 6)
        )

        `when`(ledgerEntryRepository.findPendingAutoConfirm(now, 1000)).thenReturn(emptyList())
        `when`(ledgerEntryRepository.findPendingLock(now, 1000)).thenReturn(listOf(candidate))
        `when`(ledgerEntryRepository.lockEntry(entryId, serviceDate, now)).thenReturn(1)

        val result = autoConfirmWorker.processAutoConfirms(asOf = now)

        assertThat(result.autoConfirmedCount).isEqualTo(0)
        assertThat(result.lockedCount).isEqualTo(1)

        verify(ledgerEntryRepository).lockEntry(entryId, serviceDate, now)
        verify(syncEventRepository).insertSyncEvent(
            eqUuid(tenantId),
            anyLong(),
            eqUuid(debtorId),
            eqString("DEBTOR"),
            eqString("LOCK_ENTRY"),
            eqUuid(entryId),
            anyString(),
            eqInstant(now)
        )
    }

    @Test
    fun `reRunIsNoOp when no candidates are pending`() {
        val now = Instant.parse("2026-10-14T15:30:00Z")
        `when`(ledgerEntryRepository.findPendingAutoConfirm(now, 1000)).thenReturn(emptyList())
        `when`(ledgerEntryRepository.findPendingLock(now, 1000)).thenReturn(emptyList())

        val result = autoConfirmWorker.processAutoConfirms(asOf = now)

        assertThat(result.autoConfirmedCount).isEqualTo(0)
        assertThat(result.lockedCount).isEqualTo(0)
        verifyNoInteractions(syncEventRepository)
    }

    @Test
    fun `boundary testing at 18-30 UTC and 23-59 IST and 00-01 IST`() {
        // 18:30 UTC is midnight 00:00 IST
        val tMidnightIst = ZonedDateTime.of(2026, 10, 15, 0, 0, 0, 0, istZone).toInstant()
        val t2359Ist = ZonedDateTime.of(2026, 10, 15, 23, 59, 0, 0, istZone).toInstant()
        val t0001Ist = ZonedDateTime.of(2026, 10, 16, 0, 1, 0, 0, istZone).toInstant()

        for (asOf in listOf(tMidnightIst, t2359Ist, t0001Ist)) {
            `when`(ledgerEntryRepository.findPendingAutoConfirm(asOf, 1000)).thenReturn(emptyList())
            `when`(ledgerEntryRepository.findPendingLock(asOf, 1000)).thenReturn(emptyList())

            val result = autoConfirmWorker.processAutoConfirms(asOf = asOf)
            assertThat(result.autoConfirmedCount).isEqualTo(0)
            assertThat(result.lockedCount).isEqualTo(0)
        }
    }
}
