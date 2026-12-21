package `in`.saajhakhata.api.statement

import `in`.saajhakhata.security.guard.PlanGuard
import `in`.saajhakhata.security.guard.RoleGuard
import `in`.saajhakhata.security.tenant.TenantContextHolder
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/v1/reports")
class ReportController(
    private val statementService: StatementService,
    private val roleGuard: RoleGuard,
    private val planGuard: PlanGuard
) {

    @GetMapping("/month")
    fun getMonthlyReport(
        @RequestParam("ym") ym: String
    ): ResponseEntity<TenantMonthlyReport> {
        roleGuard.requireOwner()
        val ctx = TenantContextHolder.require()
        planGuard.checkCanAccessReports(ctx.tenantId)

        val report = statementService.getTenantMonthlyReport(ctx.tenantId, ym)
        return ResponseEntity.ok(report)
    }
}
