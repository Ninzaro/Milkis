package `in`.saajhakhata.api.payment

import `in`.saajhakhata.api.payment.razorpay.CollectLinkDto
import `in`.saajhakhata.api.payment.razorpay.CreateCollectLinkRequest
import `in`.saajhakhata.api.payment.razorpay.PaymentLinkService
import `in`.saajhakhata.security.tenant.TenantContextHolder
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException
import java.util.UUID

@RestController
@RequestMapping("/v1")
class PaymentController(
    private val paymentService: PaymentService,
    private val paymentLinkService: PaymentLinkService
) {

    @PostMapping("/payments/cash")
    fun recordCashPayment(
        @RequestBody request: CashPaymentRequest
    ): ResponseEntity<PaymentDto> {
        val ctx = TenantContextHolder.require()
        val response = paymentService.recordCashPayment(ctx.tenantId, ctx.user, request)
        return ResponseEntity.status(HttpStatus.CREATED).body(response)
    }

    @PostMapping("/payments/link")
    fun createPaymentLink(
        @RequestBody request: CreateCollectLinkRequest
    ): ResponseEntity<CollectLinkDto> {
        val ctx = TenantContextHolder.require()
        val response = paymentLinkService.createPaymentLink(ctx.tenantId, ctx.user, request)
        return ResponseEntity.status(HttpStatus.CREATED).body(response)
    }

    @GetMapping("/payments")
    fun listPayments(
        @RequestParam("debtor_id", required = false) debtorId: UUID?
    ): ResponseEntity<List<PaymentDto>> {
        val ctx = TenantContextHolder.require()
        val payments = if (ctx.role == "HOUSEHOLD") {
            val boundDebtorId = ctx.debtorId
            if (boundDebtorId == null || (debtorId != null && boundDebtorId != debtorId)) {
                throw ResponseStatusException(HttpStatus.FORBIDDEN, "Cross-debtor inspection forbidden")
            }
            paymentService.getPaymentsForDebtor(ctx.tenantId, boundDebtorId)
        } else {
            if (debtorId != null) {
                paymentService.getPaymentsForDebtor(ctx.tenantId, debtorId)
            } else {
                paymentService.getPaymentsForTenant(ctx.tenantId)
            }
        }
        return ResponseEntity.ok(payments)
    }

    @GetMapping("/debtors/{id}/balance")
    fun getDebtorBalance(
        @PathVariable("id") debtorId: UUID
    ): ResponseEntity<DebtorBalanceResponse> {
        val ctx = TenantContextHolder.require()
        if (ctx.role == "HOUSEHOLD" && ctx.debtorId != debtorId) {
            throw ResponseStatusException(HttpStatus.FORBIDDEN, "Cross-debtor balance inspection forbidden")
        }
        val response = paymentService.getDebtorBalance(ctx.tenantId, debtorId)
        return ResponseEntity.ok(response)
    }
}
