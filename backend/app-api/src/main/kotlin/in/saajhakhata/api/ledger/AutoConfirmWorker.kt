package `in`.saajhakhata.api.ledger

import com.fasterxml.jackson.databind.ObjectMapper
import `in`.saajhakhata.persist.entity.LedgerEntryEntity
import `in`.saajhakhata.persist.repository.LedgerEntryRepository
import `in`.saajhakhata.persist.repository.SyncEventRepository
import `in`.saajhakhata.persist.repository.TenantRepository
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Clock
import java.time.Instant
import java.util.UUID

data class AutoConfirmResult(
    val autoConfirmedCount: Int,
    val lockedCount: Int
)

@Component
class AutoConfirmWorker(
    private val ledgerEntryRepository: LedgerEntryRepository,
    private val tenantRepository: TenantRepository,
    private val syncEventRepository: SyncEventRepository,
    private val objectMapper: ObjectMapper,
    @Autowired(required = false)
    private val transactionManager: PlatformTransactionManager? = null,
    private val clock: Clock = Clock.systemUTC()
) {
    private val logger = LoggerFactory.getLogger(AutoConfirmWorker::class.java)
    private val txTemplate = transactionManager?.let { TransactionTemplate(it) }

    private fun <T> runInTx(block: () -> T): T {
        return txTemplate?.execute { block() } ?: block()
    }

    /**
     * Scheduled every 5 minutes with a dedicated run at 21:00 IST pinned to Asia/Kolkata (§8).
     */
    @Scheduled(cron = "0 */5 * * * *", zone = "Asia/Kolkata")
    fun scheduledRun() {
        processAutoConfirms()
    }

    /**
     * Executes auto-confirm and lock sweeps idempotently.
     */
    fun processAutoConfirms(asOf: Instant = clock.instant(), batchSize: Int = 1000): AutoConfirmResult {
        var totalAutoConfirmed = 0
        var totalLocked = 0

        // 1. Drain pending auto-confirms (PENDING_CONFIRM -> AUTO_CONFIRMED)
        for (batch in 0 until 10) {
            val batchCount = runInTx {
                val candidates = ledgerEntryRepository.findPendingAutoConfirm(asOf, batchSize)
                var count = 0
                for (candidate in candidates) {
                    val rowsUpdated = ledgerEntryRepository.autoConfirmEntry(
                        id = candidate.id,
                        serviceDate = candidate.serviceDate,
                        updatedAt = asOf
                    )
                    if (rowsUpdated > 0) {
                        val autoConfirmed = candidate.copy(
                            confirmState = "AUTO_CONFIRMED",
                            confirmedVia = "AUTO",
                            rowVersion = candidate.rowVersion + 1,
                            updatedAt = asOf
                        )
                        emitSyncEvent(
                            tenantId = candidate.tenantId,
                            debtorId = candidate.debtorId,
                            visibility = "DEBTOR",
                            op = "AUTO_CONFIRM_ENTRY",
                            rowPk = candidate.id,
                            payloadObj = autoConfirmed,
                            createdAt = asOf
                        )
                        count++
                    }
                }
                count
            }
            totalAutoConfirmed += batchCount
            if (batchCount < batchSize) break
        }

        // 2. Drain pending locks (CONFIRMED, AUTO_CONFIRMED, DISPUTED -> LOCKED)
        for (batch in 0 until 10) {
            val batchCount = runInTx {
                val candidates = ledgerEntryRepository.findPendingLock(asOf, batchSize)
                var count = 0
                for (candidate in candidates) {
                    val rowsUpdated = ledgerEntryRepository.lockEntry(
                        id = candidate.id,
                        serviceDate = candidate.serviceDate,
                        updatedAt = asOf
                    )
                    if (rowsUpdated > 0) {
                        val locked = candidate.copy(
                            confirmState = "LOCKED",
                            rowVersion = candidate.rowVersion + 1,
                            updatedAt = asOf
                        )
                        emitSyncEvent(
                            tenantId = candidate.tenantId,
                            debtorId = candidate.debtorId,
                            visibility = "DEBTOR",
                            op = "LOCK_ENTRY",
                            rowPk = candidate.id,
                            payloadObj = locked,
                            createdAt = asOf
                        )
                        count++
                    }
                }
                count
            }
            totalLocked += batchCount
            if (batchCount < batchSize) break
        }

        if (totalAutoConfirmed > 0 || totalLocked > 0) {
            logger.info("AutoConfirmWorker completed: autoConfirmed=$totalAutoConfirmed, locked=$totalLocked at $asOf")
        }

        return AutoConfirmResult(totalAutoConfirmed, totalLocked)
    }

    private fun emitSyncEvent(
        tenantId: UUID,
        debtorId: UUID?,
        visibility: String,
        op: String,
        rowPk: UUID,
        payloadObj: Any,
        createdAt: Instant
    ) {
        val rev = tenantRepository.incrementSyncRev(tenantId)
        val payloadJson = objectMapper.writeValueAsString(payloadObj)
        syncEventRepository.insertSyncEvent(
            tenantId = tenantId,
            rev = rev,
            debtorId = debtorId,
            visibility = visibility,
            op = op,
            rowPk = rowPk,
            payload = payloadJson,
            createdAt = createdAt
        )
    }
}
