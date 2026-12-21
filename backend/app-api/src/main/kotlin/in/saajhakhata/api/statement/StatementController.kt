package `in`.saajhakhata.api.statement

import `in`.saajhakhata.security.guard.RoleGuard
import `in`.saajhakhata.security.tenant.TenantContextHolder
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("/v1/debtors")
class StatementController(
    private val statementService: StatementService,
    private val roleGuard: RoleGuard
) {

    @GetMapping("/{id}/statement")
    fun getDebtorStatement(
        @PathVariable("id") id: UUID,
        @RequestParam("ym") ym: String
    ): ResponseEntity<DebtorMonthlyStatement> {
        val effectiveDebtorId = roleGuard.resolveDebtorId(id)
        val ctx = TenantContextHolder.require()
        val statement = statementService.getDebtorStatement(ctx.tenantId, effectiveDebtorId, ym)
        return ResponseEntity.ok(statement)
    }

    @PostMapping("/{id}/statement/dispatch")
    fun dispatchStatement(
        @PathVariable("id") id: UUID,
        @RequestParam("ym") ym: String
    ): ResponseEntity<DispatchStatementResponse> {
        roleGuard.requireOwner()
        val ctx = TenantContextHolder.require()
        val response = statementService.dispatchStatement(ctx.tenantId, id, ym)
        return ResponseEntity.ok(response)
    }
}
