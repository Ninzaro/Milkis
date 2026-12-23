package `in`.saajhakhata.api.whatsapp

import com.fasterxml.jackson.databind.ObjectMapper
import `in`.saajhakhata.api.payment.razorpay.RazorpaySignatureVerifier
import `in`.saajhakhata.domain.id.UuidV7
import `in`.saajhakhata.persist.entity.IntentEntity
import `in`.saajhakhata.persist.entity.SkipWindowEntity
import `in`.saajhakhata.persist.repository.DebtorRepository
import `in`.saajhakhata.persist.repository.IntentRepository
import `in`.saajhakhata.persist.repository.ItemRepository
import `in`.saajhakhata.persist.repository.LedgerEntryRepository
import `in`.saajhakhata.persist.repository.MembershipRepository
import `in`.saajhakhata.persist.repository.SkipWindowRepository
import `in`.saajhakhata.persist.repository.SyncEventRepository
import `in`.saajhakhata.persist.repository.TenantRepository
import `in`.saajhakhata.security.phone.PhoneUtils
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.time.Instant
import java.util.UUID

@RestController
@RequestMapping("/hooks/whatsapp")
class WhatsAppWebhookController(
    private val parser: WhatsAppInboundParser,
    private val whatsAppClient: WhatsAppClient,
    private val membershipRepository: MembershipRepository,
    private val debtorRepository: DebtorRepository,
    private val ledgerEntryRepository: LedgerEntryRepository,
    private val syncEventRepository: SyncEventRepository,
    private val intentRepository: IntentRepository,
    private val skipWindowRepository: SkipWindowRepository,
    private val itemRepository: ItemRepository,
    private val tenantRepository: TenantRepository,
    private val objectMapper: ObjectMapper,
    @Value("\${saajha.whatsapp.verify-token:}")
    private val configuredVerifyToken: String,
    @Value("\${saajha.whatsapp.app-secret:}")
    private val appSecret: String
) {
    private val log = LoggerFactory.getLogger(WhatsAppWebhookController::class.java)

    /**
     * Meta Webhook Verification Challenge (§13).
     * Meta sends a GET request with hub.mode, hub.challenge, hub.verify_token.
     */
    @GetMapping
    fun verifyWebhook(
        @RequestParam("hub.mode", required = false) mode: String?,
        @RequestParam("hub.challenge", required = false) challenge: String?,
        @RequestParam("hub.verify_token", required = false) verifyToken: String?
    ): ResponseEntity<String> {
        return if (mode == "subscribe" && configuredVerifyToken.isNotBlank() && verifyToken == configuredVerifyToken) {
            log.info("WhatsApp webhook verified successfully")
            ResponseEntity.ok(challenge ?: "")
        } else {
            log.warn("WhatsApp webhook verification failed: mode={}, token mismatch", mode)
            ResponseEntity.status(HttpStatus.FORBIDDEN).body("Verification failed")
        }
    }

    /**
     * Inbound Messages Intake (§14).
     * Dispatches confirmations, disputes, intents, and skips.
     *
     * Meta signs the raw body with the app secret (X-Hub-Signature-256: sha256=<hex>).
     * Without this check anyone could answer on behalf of any household.
     */
    @PostMapping
    @Transactional
    fun handleIncomingMessage(
        @RequestHeader("X-Hub-Signature-256", required = false) signature: String?,
        @RequestBody rawBody: String
    ): ResponseEntity<Map<String, String>> {
        if (signature == null || !RazorpaySignatureVerifier.verify(rawBody, signature.removePrefix("sha256="), appSecret)) {
            log.warn("Invalid WhatsApp webhook signature")
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(mapOf("error" to "Invalid signature"))
        }

        val payload = try {
            objectMapper.readValue(rawBody, WhatsAppWebhookPayload::class.java)
        } catch (ex: Exception) {
            return ResponseEntity.badRequest().body(mapOf("error" to "Malformed payload"))
        }

        for (entry in payload.entry) {
            for (change in entry.changes) {
                val value = change.value ?: continue
                for (msg in value.messages) {
                    processMessage(msg)
                }
            }
        }
        return ResponseEntity.ok(mapOf("status" to "EVENT_RECEIVED"))
    }

    private fun processMessage(msg: WhatsAppIncomingMessage) {
        val rawPhone = msg.from
        val normalizedPhone = PhoneUtils.normalizeInE164(rawPhone)
        if (normalizedPhone == null) {
            log.warn("Invalid phone format from sender: {}", rawPhone.takeLast(4))
            return
        }
        val textBody = msg.text?.body
        val buttonPayload = msg.button?.payload ?: msg.interactive?.buttonReply?.id

        val parsed = parser.parse(text = textBody, buttonPayload = buttonPayload)
        log.info("Parsed WhatsApp message from {} as {}", rawPhone.takeLast(4), parsed::class.simpleName)

        val memberships = membershipRepository.findAllByPhone(normalizedPhone)
            .filter { it.role == "HOUSEHOLD" && it.status == "ACTIVE" }

        if (memberships.isEmpty()) {
            log.warn("No active household membership found for sender {}", rawPhone.takeLast(4))
            return
        }

        // Each customer phone is linked to debtor profiles across tenants
        for (membership in memberships) {
            val debtor = debtorRepository.findByPrimaryMembershipId(membership.id) ?: continue
            val tenantId = debtor.tenantId
            val now = Instant.now()

            when (parsed) {
                is ParsedInboundIntent.Confirm -> {
                    handleConfirm(tenantId, debtor.id, parsed.entryId, now)
                }
                is ParsedInboundIntent.Dispute -> {
                    handleDispute(tenantId, debtor.id, parsed.entryId, parsed.reason, now)
                }
                is ParsedInboundIntent.Skip -> {
                    val skip = SkipWindowEntity(
                        id = UuidV7.newId(),
                        tenantId = tenantId,
                        debtorId = debtor.id,
                        fromDate = parsed.fromDate,
                        toDate = parsed.toDate,
                        note = parsed.note,
                        createdBy = membership.userId ?: debtor.id,
                        createdAt = now,
                        updatedAt = now
                    )
                    skipWindowRepository.save(skip)
                    emitSyncEvent(tenantId, debtor.id, "UPSERT_SKIP", skip.id, skip, now)
                }
                is ParsedInboundIntent.Intent -> {
                    // A message names no product, so the quantity is for milk
                    val item = itemRepository.findByTenantIdAndSku(tenantId, "milk")
                    if (item == null) {
                        log.warn("WhatsApp order ignored: tenant {} sells no milk item", tenantId)
                        continue
                    }
                    val intent = intentRepository.findByTenantIdAndDebtorIdAndItemIdAndServiceDate(
                        tenantId, debtor.id, item.id, parsed.serviceDate
                    )?.copy(qtyMilli = parsed.qtyMilli, source = "WHATSAPP", updatedAt = now) ?: IntentEntity(
                        id = UuidV7.newId(),
                        tenantId = tenantId,
                        debtorId = debtor.id,
                        itemId = item.id,
                        serviceDate = parsed.serviceDate,
                        qtyMilli = parsed.qtyMilli,
                        source = "WHATSAPP",
                        createdAt = now,
                        updatedAt = now
                    )
                    intentRepository.save(intent)
                    emitSyncEvent(tenantId, debtor.id, "UPSERT_INTENT", intent.id, intent, now)
                }
                is ParsedInboundIntent.Unparsed -> {
                    log.info("Unparsed WhatsApp message from {}", rawPhone.takeLast(4))
                }
            }
        }
    }

    private fun handleConfirm(tenantId: UUID, debtorId: UUID, specificEntryId: UUID?, now: Instant) {
        val pendingEntries = if (specificEntryId != null) {
            ledgerEntryRepository.findByTenantIdAndId(tenantId, specificEntryId)
                ?.takeIf { it.debtorId == debtorId }
                ?.let { listOf(it) } ?: emptyList()
        } else {
            ledgerEntryRepository.findPendingConfirmByDebtor(tenantId, debtorId)
        }

        for (entry in pendingEntries) {
            if (entry.confirmState == "PENDING_CONFIRM") {
                val confirmed = entry.copy(
                    confirmState = "CONFIRMED",
                    confirmedVia = "WA",
                    rowVersion = entry.rowVersion + 1,
                    updatedAt = now
                )
                ledgerEntryRepository.save(confirmed)
                emitSyncEvent(tenantId, debtorId, "CONFIRM_ENTRY", confirmed.id, confirmed, now)
            }
        }
    }

    private fun handleDispute(tenantId: UUID, debtorId: UUID, specificEntryId: UUID?, reason: String?, now: Instant) {
        val targetEntries = if (specificEntryId != null) {
            ledgerEntryRepository.findByTenantIdAndId(tenantId, specificEntryId)
                ?.takeIf { it.debtorId == debtorId }
                ?.let { listOf(it) } ?: emptyList()
        } else {
            ledgerEntryRepository.findPendingConfirmByDebtor(tenantId, debtorId)
        }

        val target = targetEntries.firstOrNull() ?: return
        // Same rules as a dispute from the app
        val disputable = target.confirmState in setOf("PENDING_CONFIRM", "CONFIRMED", "AUTO_CONFIRMED") &&
            !now.isAfter(target.disputeUntil)
        if (disputable && target.disputeCount == 0) {
            val disputed = target.copy(
                confirmState = "DISPUTED",
                disputeCount = target.disputeCount + 1,
                rowVersion = target.rowVersion + 1,
                updatedAt = now
            )
            ledgerEntryRepository.save(disputed)
            emitSyncEvent(tenantId, debtorId, "DISPUTE_ENTRY", disputed.id, disputed, now)
        }
    }

    private fun emitSyncEvent(tenantId: UUID, debtorId: UUID, op: String, rowPk: UUID, payloadObj: Any, now: Instant) {
        val payloadStr = objectMapper.writeValueAsString(payloadObj)
        syncEventRepository.insertSyncEvent(
            tenantId = tenantId,
            rev = tenantRepository.incrementSyncRev(tenantId),
            debtorId = debtorId,
            visibility = "DEBTOR",
            op = op,
            rowPk = rowPk,
            payload = payloadStr,
            createdAt = now
        )
    }
}
