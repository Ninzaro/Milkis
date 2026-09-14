package `in`.saajhakhata.api.ledger

import `in`.saajhakhata.security.tenant.TenantContextHolder
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("/v1")
class LedgerController(
    private val ledgerService: LedgerService,
    private val skipIntentService: SkipIntentService
) {

    @PostMapping("/entries/{id}/confirm")
    fun confirmEntry(
        @PathVariable("id") entryId: UUID,
        @RequestBody(required = false) request: ConfirmEntryRequest?
    ): ResponseEntity<ConfirmEntryResponse> {
        val ctx = TenantContextHolder.require()
        val req = request ?: ConfirmEntryRequest()
        val response = ledgerService.confirmEntry(ctx.tenantId, ctx.user, ctx.role, ctx.debtorId, entryId, req)
        return ResponseEntity.ok(response)
    }

    @PostMapping("/entries/{id}/dispute")
    fun disputeEntry(
        @PathVariable("id") entryId: UUID,
        @RequestBody(required = false) request: DisputeEntryRequest?
    ): ResponseEntity<DisputeEntryResponse> {
        val ctx = TenantContextHolder.require()
        val req = request ?: DisputeEntryRequest()
        val response = ledgerService.disputeEntry(ctx.tenantId, ctx.user, ctx.role, ctx.debtorId, entryId, req)
        return ResponseEntity.ok(response)
    }

    @PostMapping("/entries/{id}/resolve")
    fun resolveDispute(
        @PathVariable("id") entryId: UUID,
        @RequestBody request: ResolveDisputeRequest
    ): ResponseEntity<ResolveDisputeResponse> {
        val ctx = TenantContextHolder.require()
        val response = ledgerService.resolveDispute(ctx.tenantId, ctx.user, ctx.role, entryId, request)
        return ResponseEntity.ok(response)
    }

    @PostMapping("/entries/{id}/correct")
    fun correctEntry(
        @PathVariable("id") entryId: UUID,
        @RequestBody request: CorrectEntryRequest
    ): ResponseEntity<CorrectEntryResponse> {
        val ctx = TenantContextHolder.require()
        val response = ledgerService.correctEntry(ctx.tenantId, ctx.user, ctx.role, entryId, request)
        return ResponseEntity.ok(response)
    }

    @PostMapping("/entries/{id}/takeover")
    fun takeoverEntry(
        @PathVariable("id") entryId: UUID,
        @RequestBody request: TakeoverEntryRequest
    ): ResponseEntity<TakeoverEntryResponse> {
        val ctx = TenantContextHolder.require()
        val response = ledgerService.takeoverEntry(ctx.tenantId, ctx.user, ctx.role, entryId, request)
        return ResponseEntity.ok(response)
    }

    @PostMapping("/entries/{id}/void")
    fun voidEntry(
        @PathVariable("id") entryId: UUID
    ): ResponseEntity<ResolveDisputeResponse> {
        val ctx = TenantContextHolder.require()
        val response = ledgerService.voidPendingEntry(ctx.tenantId, ctx.user, ctx.role, entryId)
        return ResponseEntity.ok(response)
    }

    @GetMapping("/debtors/{id}/ledger")
    fun getDebtorLedger(
        @PathVariable("id") debtorId: UUID
    ): ResponseEntity<DebtorLedgerResponse> {
        val ctx = TenantContextHolder.require()
        val response = ledgerService.getDebtorLedger(ctx.tenantId, ctx.user, ctx.role, ctx.debtorId, debtorId)
        return ResponseEntity.ok(response)
    }

    @PostMapping("/debtors/{id}/skips")
    fun createSkip(
        @PathVariable("id") debtorId: UUID,
        @RequestBody request: CreateSkipRequest
    ): ResponseEntity<SkipResponse> {
        val ctx = TenantContextHolder.require()
        val response = skipIntentService.createSkipWindow(ctx.tenantId, ctx.user, ctx.role, ctx.debtorId, debtorId, request)
        return ResponseEntity.status(HttpStatus.CREATED).body(response)
    }

    @DeleteMapping("/skips/{id}")
    fun deleteSkip(
        @PathVariable("id") skipId: UUID
    ): ResponseEntity<Void> {
        val ctx = TenantContextHolder.require()
        skipIntentService.deleteSkipWindow(ctx.tenantId, ctx.user, ctx.role, ctx.debtorId, skipId)
        return ResponseEntity.noContent().build()
    }

    @GetMapping("/debtors/{id}/skips")
    fun getDebtorSkips(
        @PathVariable("id") debtorId: UUID
    ): ResponseEntity<List<SkipResponse>> {
        val ctx = TenantContextHolder.require()
        val response = skipIntentService.getDebtorSkips(ctx.tenantId, ctx.user, ctx.role, ctx.debtorId, debtorId)
        return ResponseEntity.ok(response)
    }

    @PostMapping("/debtors/{id}/intents")
    fun createIntent(
        @PathVariable("id") debtorId: UUID,
        @RequestBody request: CreateIntentRequest
    ): ResponseEntity<IntentResponse> {
        val ctx = TenantContextHolder.require()
        val response = skipIntentService.createIntent(ctx.tenantId, ctx.user, ctx.role, ctx.debtorId, debtorId, request)
        return ResponseEntity.status(HttpStatus.CREATED).body(response)
    }

    @GetMapping("/debtors/{id}/intents")
    fun getDebtorIntents(
        @PathVariable("id") debtorId: UUID
    ): ResponseEntity<List<IntentResponse>> {
        val ctx = TenantContextHolder.require()
        val response = skipIntentService.getDebtorIntents(ctx.tenantId, ctx.user, ctx.role, ctx.debtorId, debtorId)
        return ResponseEntity.ok(response)
    }
}
