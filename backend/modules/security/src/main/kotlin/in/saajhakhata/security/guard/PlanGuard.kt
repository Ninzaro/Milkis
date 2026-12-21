package `in`.saajhakhata.security.guard

import `in`.saajhakhata.persist.repository.DebtorRepository
import `in`.saajhakhata.persist.repository.MembershipRepository
import `in`.saajhakhata.persist.repository.PlanRepository
import `in`.saajhakhata.persist.repository.SubscriptionRepository
import java.util.UUID
import org.springframework.stereotype.Component

/**
 * Enforces subscription limits and feature gating (§15).
 *
 * Invariant (§15, line 936):
 * Household mutations (confirm, dispute, intent, skip) are NEVER blocked by vendor non-pay or expired subscription.
 */
@Component
class PlanGuard(
    private val subscriptionRepository: SubscriptionRepository,
    private val planRepository: PlanRepository,
    private val debtorRepository: DebtorRepository,
    private val membershipRepository: MembershipRepository
) {

    /**
     * Checks if a new household/debtor can be added to the tenant without exceeding plan caps.
     */
    fun checkCanAddHousehold(tenantId: UUID) {
        checkCanAddHouseholds(tenantId, 1)
    }

    /**
     * Checks if multiple households/debtors can be added to the tenant without exceeding plan caps.
     */
    fun checkCanAddHouseholds(tenantId: UUID, additionalCount: Int) {
        if (additionalCount <= 0) return
        val subscription = subscriptionRepository.findByTenantId(tenantId)
            ?: throw SubscriptionExpiredException("NO_SUBSCRIPTION", "Tenant has no active subscription")

        val plan = planRepository.findById(subscription.planId).orElse(null)
            ?: throw SubscriptionExpiredException("PLAN_NOT_FOUND", "Plan ${subscription.planId} not found")

        val currentCount = debtorRepository.countByTenantId(tenantId)
        if (currentCount + additionalCount > plan.maxHouseholds) {
            throw PlanLimitExceededException(
                "PLAN_LIMIT",
                "Cannot add $additionalCount household(s): current count ($currentCount) would exceed plan cap (${plan.maxHouseholds})"
            )
        }
    }

    /**
     * Checks if a new helper seat can be added to the tenant without exceeding plan caps.
     */
    fun checkCanAddHelper(tenantId: UUID) {
        val subscription = subscriptionRepository.findByTenantId(tenantId)
            ?: throw SubscriptionExpiredException("NO_SUBSCRIPTION", "Tenant has no active subscription")

        val plan = planRepository.findById(subscription.planId).orElse(null)
            ?: throw SubscriptionExpiredException("PLAN_NOT_FOUND", "Plan ${subscription.planId} not found")

        val currentCount = membershipRepository.countByTenantIdAndRoleAndStatus(tenantId, "HELPER", "ACTIVE")
        if (currentCount >= plan.maxHelpers) {
            throw PlanLimitExceededException(
                "PLAN_LIMIT",
                "Cannot add helper: current count ($currentCount) reaches plan seat cap (${plan.maxHelpers})"
            )
        }
    }

    /**
     * Validates whether mutations are permitted for the calling role.
     * Invariant: Household writes (confirm, dispute, intent, skip) are ALWAYS allowed,
     * even if the vendor subscription is expired.
     */
    fun checkMutationAllowed(tenantId: UUID, role: String) {
        // Household operations are permanently exempt from vendor subscription expiry (§15)
        if (role == "HOUSEHOLD") {
            return
        }

        val subscription = subscriptionRepository.findByTenantId(tenantId)
            ?: throw SubscriptionExpiredException("NO_SUBSCRIPTION", "Tenant has no active subscription")

        if (subscription.status == "EXPIRED" || subscription.status == "CANCELLED") {
            throw SubscriptionExpiredException(
                "SUBSCRIPTION_EXPIRED",
                "Vendor mutations are blocked because the tenant subscription has expired"
            )
        }
    }

    /**
     * Checks if tenant has active subscription to generate/view aggregate reports (§15).
     */
    fun checkCanAccessReports(tenantId: UUID) {
        val subscription = subscriptionRepository.findByTenantId(tenantId)
            ?: throw SubscriptionExpiredException("NO_SUBSCRIPTION", "Tenant has no active subscription")

        if (subscription.status == "EXPIRED" || subscription.status == "CANCELLED") {
            throw SubscriptionExpiredException(
                "SUBSCRIPTION_EXPIRED",
                "Monthly reports require an active subscription"
            )
        }
    }
}
