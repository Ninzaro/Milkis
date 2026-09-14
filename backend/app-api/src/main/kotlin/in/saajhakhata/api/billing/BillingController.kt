package `in`.saajhakhata.api.billing

import `in`.saajhakhata.persist.repository.DebtorRepository
import `in`.saajhakhata.persist.repository.MembershipRepository
import `in`.saajhakhata.persist.repository.PlanRepository
import `in`.saajhakhata.persist.repository.SubscriptionRepository
import `in`.saajhakhata.security.guard.RoleGuard
import `in`.saajhakhata.security.tenant.TenantContextHolder
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

data class BillingInfoResponse(
    val plan_id: String,
    val plan_name: String,
    val subscription_status: String,
    val household_count: Long,
    val max_households: Int,
    val helper_count: Long,
    val max_helpers: Int
)

@RestController
@RequestMapping("/v1/billing")
class BillingController(
    private val subscriptionRepository: SubscriptionRepository,
    private val planRepository: PlanRepository,
    private val debtorRepository: DebtorRepository,
    private val membershipRepository: MembershipRepository,
    private val roleGuard: RoleGuard
) {

    @GetMapping
    fun getBillingInfo(): ResponseEntity<BillingInfoResponse> {
        // Only OWNER can access the billing portal (§7, §24)
        roleGuard.requireOwner()
        val ctx = TenantContextHolder.require()

        val subscription = subscriptionRepository.findByTenantId(ctx.tenantId)
        val plan = subscription?.let { planRepository.findById(it.planId).orElse(null) }

        val households = debtorRepository.countByTenantId(ctx.tenantId)
        val helpers = membershipRepository.countByTenantIdAndRole(ctx.tenantId, "HELPER")

        return ResponseEntity.ok(
            BillingInfoResponse(
                plan_id = plan?.id ?: "none",
                plan_name = plan?.name ?: "None",
                subscription_status = subscription?.status ?: "NONE",
                household_count = households,
                max_households = plan?.maxHouseholds ?: 0,
                helper_count = helpers,
                max_helpers = plan?.maxHelpers ?: 0
            )
        )
    }
}
