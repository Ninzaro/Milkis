package `in`.saajhakhata.api.statement

import `in`.saajhakhata.api.notify.PushNotificationService
import `in`.saajhakhata.persist.repository.DebtorRepository
import `in`.saajhakhata.persist.repository.ItemRepository
import `in`.saajhakhata.persist.repository.LedgerEntryRepository
import `in`.saajhakhata.persist.repository.MembershipRepository
import `in`.saajhakhata.persist.repository.PaymentRepository
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.web.server.ResponseStatusException
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale
import java.util.UUID

@Service
class StatementService(
    private val debtorRepository: DebtorRepository,
    private val membershipRepository: MembershipRepository,
    private val ledgerEntryRepository: LedgerEntryRepository,
    private val paymentRepository: PaymentRepository,
    private val itemRepository: ItemRepository,
    private val pushNotificationService: PushNotificationService
) {
    private val zoneId = ZoneId.of("Asia/Kolkata")

    fun getDebtorStatement(tenantId: UUID, debtorId: UUID, ym: String): DebtorMonthlyStatement {
        val yearMonth = try {
            YearMonth.parse(ym)
        } catch (e: Exception) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid year-month format, expected YYYY-MM")
        }

        val debtor = debtorRepository.findByTenantIdAndId(tenantId, debtorId)
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Debtor not found")

        val debtorPhone = membershipRepository.findById(debtor.primaryMembershipId)
            .map { it.phone }
            .orElse(null)

        val itemsMap = itemRepository.findAllByTenantId(tenantId).associateBy { it.id }

        val startDate = yearMonth.atDay(1)
        val endDate = yearMonth.atEndOfMonth()
        val startInstant = startDate.atStartOfDay(zoneId).toInstant()
        val endInstant = yearMonth.plusMonths(1).atDay(1).atStartOfDay(zoneId).toInstant().minusNanos(1)

        val billedBefore = ledgerEntryRepository.sumBilledBefore(tenantId, debtorId, startDate)
        val paidBefore = paymentRepository.sumPostedBefore(tenantId, debtorId, startInstant)
        val openingBalancePaise = billedBefore - paidBefore

        val rawEntries = ledgerEntryRepository.findDebtorEntriesBetween(tenantId, debtorId, startDate, endDate)
        val deliveryItems = rawEntries.map { entry ->
            DebtorStatementLineItem(
                id = entry.id,
                service_date = entry.serviceDate,
                item_id = entry.itemId,
                item_name = itemsMap[entry.itemId]?.name,
                qty_milli = entry.qtyMilli,
                rate_paise = entry.ratePaise,
                amount_paise = entry.amountPaise,
                confirm_state = entry.confirmState
            )
        }
        val totalDeliveriesPaise = deliveryItems.sumOf { it.amount_paise }

        val rawPayments = paymentRepository.findDebtorPaymentsBetween(tenantId, debtorId, startInstant, endInstant)
        val paymentItems = rawPayments.map { payment ->
            DebtorStatementPaymentItem(
                id = payment.id,
                posted_at = payment.postedAt ?: payment.createdAt,
                amount_paise = payment.amountPaise,
                payment_method = payment.method,
                notes = payment.note
            )
        }
        val totalPaymentsPaise = paymentItems.sumOf { it.amount_paise }

        val closingBalancePaise = openingBalancePaise + totalDeliveriesPaise - totalPaymentsPaise

        val formattedText = formatStatementText(
            debtorName = debtor.name,
            yearMonth = ym,
            openingBalancePaise = openingBalancePaise,
            totalDeliveriesPaise = totalDeliveriesPaise,
            totalPaymentsPaise = totalPaymentsPaise,
            closingBalancePaise = closingBalancePaise,
            deliveryCount = deliveryItems.size,
            paymentCount = paymentItems.size
        )

        return DebtorMonthlyStatement(
            tenant_id = tenantId,
            debtor_id = debtorId,
            debtor_name = debtor.name,
            debtor_phone = debtorPhone,
            year_month = ym,
            start_date = startDate,
            end_date = endDate,
            opening_balance_paise = openingBalancePaise,
            total_deliveries_paise = totalDeliveriesPaise,
            total_payments_paise = totalPaymentsPaise,
            closing_balance_paise = closingBalancePaise,
            deliveries = deliveryItems,
            payments = paymentItems,
            formatted_text = formattedText
        )
    }

    fun getTenantMonthlyReport(tenantId: UUID, ym: String): TenantMonthlyReport {
        val yearMonth = try {
            YearMonth.parse(ym)
        } catch (e: Exception) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid year-month format, expected YYYY-MM")
        }

        val startDate = yearMonth.atDay(1)
        val endDate = yearMonth.atEndOfMonth()
        val startInstant = startDate.atStartOfDay(zoneId).toInstant()
        val endInstant = yearMonth.plusMonths(1).atDay(1).atStartOfDay(zoneId).toInstant().minusNanos(1)

        val debtors = debtorRepository.findAllByTenantIdOrderByRouteSeqAscNameAsc(tenantId)
        val membershipsMap = membershipRepository.findAllByTenantId(tenantId).associateBy { it.id }

        val debtorSummaries = debtors.map { debtor ->
            val phone = membershipsMap[debtor.primaryMembershipId]?.phone
            val billedBefore = ledgerEntryRepository.sumBilledBefore(tenantId, debtor.id, startDate)
            val paidBefore = paymentRepository.sumPostedBefore(tenantId, debtor.id, startInstant)
            val opening = billedBefore - paidBefore

            val deliveries = ledgerEntryRepository.findDebtorEntriesBetween(tenantId, debtor.id, startDate, endDate)
            val deliveriesPaise = deliveries.sumOf { it.amountPaise }

            val payments = paymentRepository.findDebtorPaymentsBetween(tenantId, debtor.id, startInstant, endInstant)
            val paymentsPaise = payments.sumOf { it.amountPaise }

            val closing = opening + deliveriesPaise - paymentsPaise

            TenantDebtorSummary(
                debtor_id = debtor.id,
                debtor_name = debtor.name,
                debtor_phone = phone,
                opening_balance_paise = opening,
                deliveries_paise = deliveriesPaise,
                payments_paise = paymentsPaise,
                closing_balance_paise = closing
            )
        }

        val totalOpening = debtorSummaries.sumOf { it.opening_balance_paise }
        val totalDeliveries = debtorSummaries.sumOf { it.deliveries_paise }
        val totalPayments = debtorSummaries.sumOf { it.payments_paise }
        val totalClosing = debtorSummaries.sumOf { it.closing_balance_paise }

        return TenantMonthlyReport(
            tenant_id = tenantId,
            year_month = ym,
            start_date = startDate,
            end_date = endDate,
            total_debtors = debtors.size,
            total_opening_balance_paise = totalOpening,
            total_deliveries_paise = totalDeliveries,
            total_payments_paise = totalPayments,
            total_closing_balance_paise = totalClosing,
            debtors = debtorSummaries
        )
    }

    fun dispatchStatement(tenantId: UUID, debtorId: UUID, ym: String): DispatchStatementResponse {
        val statement = getDebtorStatement(tenantId, debtorId, ym)
        val ymObj = YearMonth.parse(ym)
        val monthTitle = "${ymObj.month.name.lowercase().replaceFirstChar { it.uppercase() }} ${ymObj.year}"

        val pushed = pushNotificationService.sendMonthlyStatementPrompt(
            tenantId = tenantId,
            debtorId = debtorId,
            monthName = monthTitle,
            closingPaise = statement.closing_balance_paise
        )

        val channel = if (pushed) "FCM" else "WHATSAPP_TEXT"
        val message = if (pushed) {
            "Statement prompt sent via FCM push notification"
        } else {
            "Statement ready for WhatsApp text dispatch"
        }

        return DispatchStatementResponse(
            statement = statement,
            dispatched = true,
            dispatch_channel = channel,
            message = message
        )
    }

    fun formatStatementText(
        debtorName: String,
        yearMonth: String,
        openingBalancePaise: Long,
        totalDeliveriesPaise: Long,
        totalPaymentsPaise: Long,
        closingBalancePaise: Long,
        deliveryCount: Int,
        paymentCount: Int,
        upiLink: String? = null
    ): String {
        val ym = YearMonth.parse(yearMonth)
        val monthTitle = "${ym.month.name.lowercase().replaceFirstChar { it.uppercase() }} ${ym.year}"
        val sb = StringBuilder()
        sb.appendLine("*Saajha Khata - Monthly Statement*")
        sb.appendLine("Customer: $debtorName")
        sb.appendLine("Month: $monthTitle")
        sb.appendLine("--------------------------------")
        sb.appendLine(String.format(Locale.US, "Opening Balance: ₹%,.2f", openingBalancePaise / 100.0))
        sb.appendLine(String.format(Locale.US, "Deliveries (%d): ₹%,.2f", deliveryCount, totalDeliveriesPaise / 100.0))
        sb.appendLine(String.format(Locale.US, "Payments Received (%d): ₹%,.2f", paymentCount, totalPaymentsPaise / 100.0))
        sb.appendLine("--------------------------------")
        sb.appendLine(String.format(Locale.US, "Closing Due: ₹%,.2f", closingBalancePaise / 100.0))
        if (!upiLink.isNullOrBlank()) {
            sb.appendLine()
            sb.appendLine("Pay via UPI: $upiLink")
        }
        sb.appendLine()
        sb.appendLine("*बाद में सुधार होने पर बकाया बदल सकता है। अभी बकाया ऐप में देखें।*")
        return sb.toString().trim()
    }
}
