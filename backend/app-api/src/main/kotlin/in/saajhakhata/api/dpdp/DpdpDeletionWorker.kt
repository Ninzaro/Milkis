package `in`.saajhakhata.api.dpdp

import `in`.saajhakhata.security.dpdp.DpdpDeletionService
import java.time.Instant
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

/**
 * Scheduled worker for DPDP 2023 tombstone expiration.
 * Scans for tenants past their 30-day tombstone and executes PII scrubbing.
 * By default runs daily at 02:00 IST (20:30 UTC).
 */
@Component
class DpdpDeletionWorker(
    private val dpdpDeletionService: DpdpDeletionService
) {
    private val logger = LoggerFactory.getLogger(DpdpDeletionWorker::class.java)

    @Scheduled(cron = "\${saajhakhata.dpdp.purge-cron:0 30 20 * * ?}")
    fun runPurgeJob() {
        logger.info("Starting scheduled DPDP tombstone purge worker...")
        try {
            val result = dpdpDeletionService.purgeExpiredTombstones(Instant.now())
            logger.info("DPDP tombstone purge worker finished. Purged {} tenants.", result.purgedTenantsCount)
        } catch (ex: Exception) {
            logger.error("Error during DPDP tombstone purge worker execution", ex)
        }
    }
}
