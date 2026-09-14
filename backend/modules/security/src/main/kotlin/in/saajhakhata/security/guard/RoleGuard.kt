package `in`.saajhakhata.security.guard

import `in`.saajhakhata.persist.repository.TenantRepository
import `in`.saajhakhata.security.tenant.TenantContextHolder
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID
import org.springframework.stereotype.Component

open class SecurityRuleException(val errorCode: String, message: String) : RuntimeException(message)
class ForbiddenRoleException(errorCode: String, message: String) : SecurityRuleException(errorCode, message)
class PlanLimitExceededException(errorCode: String, message: String) : SecurityRuleException(errorCode, message)
class SubscriptionExpiredException(errorCode: String, message: String) : SecurityRuleException(errorCode, message)

/**
 * Enforces the role authorization matrix (§7).
 *
 * Matrix rules:
 * - Owner: full privileges within tenant.
 * - Helper: restricted to current round actuals (today/today-1 before 11:00); cannot access billing,
 *   cannot create UPI collect links, cannot modify rates/catalog, cannot add/remove debtors.
 * - Household: strictly isolated to own debtorId; cannot access directory of debtors.
 */
@Component
class RoleGuard(
    private val tenantRepository: TenantRepository
) {

    fun requireOwner(): UUID {
        val ctx = TenantContextHolder.require()
        if (ctx.role != "OWNER") {
            throw ForbiddenRoleException("OWNER_REQUIRED", "This operation requires OWNER privileges; caller is ${ctx.role}")
        }
        return ctx.user.userId
    }

    fun requireVendor(): UUID {
        val ctx = TenantContextHolder.require()
        if (ctx.role != "OWNER" && ctx.role != "HELPER") {
            throw ForbiddenRoleException("VENDOR_REQUIRED", "This operation is restricted to vendor roles (OWNER/HELPER)")
        }
        return ctx.user.userId
    }

    fun requireHousehold(targetDebtorId: UUID? = null): UUID {
        val ctx = TenantContextHolder.require()
        if (ctx.role != "HOUSEHOLD") {
            throw ForbiddenRoleException("HOUSEHOLD_REQUIRED", "This operation is restricted to HOUSEHOLD callers")
        }
        if (ctx.debtorId == null) {
            throw ForbiddenRoleException("NO_DEBTOR_BOUND", "Household caller has no linked debtor_id in this tenant")
        }
        if (targetDebtorId != null && ctx.debtorId != targetDebtorId) {
            throw ForbiddenRoleException("FOREIGN_DEBTOR_ACCESS", "Household caller cannot access or modify a different debtor's records")
        }
        return ctx.debtorId
    }

    /**
     * Resolves the effective debtor_id for household callers (ignoring body debtorId per §24)
     * or ensures vendor has access.
     */
    fun resolveDebtorId(requestedDebtorId: UUID?): UUID {
        val ctx = TenantContextHolder.require()
        return if (ctx.role == "HOUSEHOLD") {
            ctx.debtorId ?: throw ForbiddenRoleException("NO_DEBTOR_BOUND", "Household caller has no linked debtor_id")
        } else {
            requestedDebtorId ?: throw IllegalArgumentException("debtor_id must be specified by vendor callers")
        }
    }

    /**
     * Helper privilege restrictions (§7):
     * - Helper can record actuals only for today and today-1 (before 11:00 IST).
     * - Helper cannot backdate to [today-31, today-2].
     */
    fun validateActualServiceDate(serviceDate: LocalDate, istNowDate: LocalDate, istNowTime: LocalTime) {
        val ctx = TenantContextHolder.require()
        if (ctx.role == "HELPER") {
            if (serviceDate == istNowDate) {
                return
            }
            if (serviceDate == istNowDate.minusDays(1)) {
                if (istNowTime.isAfter(LocalTime.of(11, 0))) {
                    throw ForbiddenRoleException("HELPER_ROUND_WINDOW_EXPIRED", "Helper cannot record actuals for yesterday after 11:00 IST")
                }
                return
            }
            throw ForbiddenRoleException("HELPER_BACKDATE_FORBIDDEN", "Helper cannot backdate actuals to $serviceDate")
        }
    }

    /**
     * Helper cash collection check (§7):
     * Permitted only if tenant.helper_can_cash == true.
     */
    fun requireHelperCashAllowed() {
        val ctx = TenantContextHolder.require()
        if (ctx.role == "HELPER") {
            val tenant = tenantRepository.findById(ctx.tenantId).orElse(null)
            if (tenant == null || !tenant.helperCanCash) {
                throw ForbiddenRoleException("HELPER_CASH_DISABLED", "Helper cash recording is disabled for this tenant")
            }
        }
    }
}
