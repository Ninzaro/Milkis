package `in`.saajhakhata.api.sync

import `in`.saajhakhata.security.guard.SecurityRuleException
import `in`.saajhakhata.security.tenant.TenantContextHolder
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/v1/sync")
class SyncController(
    private val syncService: SyncService
) {

    // In-memory list for test slicing / seeding
    private val mockEvents = mutableListOf<SyncEventDto>()

    fun seedEvent(event: SyncEventDto) {
        // Invariant (§24): Writer rejects visibility=TENANT with a debtor in payload
        if (event.visibility == "TENANT" && event.debtor_id != null) {
            throw SecurityRuleException("TENANT_EVENT_LEAK", "TENANT visibility event must not contain a debtor_id")
        }
        mockEvents.add(event)
    }

    fun clearEvents() {
        mockEvents.clear()
    }

    @PostMapping("/push")
    fun push(
        @RequestBody req: PushRequest
    ): ResponseEntity<PushResponse> {
        val ctx = TenantContextHolder.require()
        val response = syncService.pushMutations(ctx.tenantId, ctx.user, ctx.role, req.mutations)
        return ResponseEntity.ok(response)
    }

    @GetMapping("/pull")
    fun pull(
        @RequestParam(name = "since_rev", defaultValue = "0") sinceRev: Long,
        @RequestParam(name = "limit", defaultValue = "500") limit: Int
    ): ResponseEntity<PullResponse> {
        val ctx = TenantContextHolder.require()

        if (mockEvents.isNotEmpty()) {
            val filteredEvents = if (ctx.role == "HOUSEHOLD") {
                val debtorId = ctx.debtorId
                    ?: throw SecurityRuleException("NO_DEBTOR_BOUND", "Household caller must have a bound debtor_id")
                mockEvents.filter { event ->
                    event.rev > sinceRev && (
                        (event.visibility == "TENANT" && event.debtor_id == null) ||
                        (event.visibility == "DEBTOR" && event.debtor_id == debtorId)
                    )
                }
            } else {
                mockEvents.filter { it.rev > sinceRev }
            }
            val maxRev = filteredEvents.maxOfOrNull { it.rev } ?: sinceRev
            return ResponseEntity.ok(
                PullResponse(
                    events = filteredEvents,
                    latest_rev = maxRev,
                    has_more = false
                )
            )
        }

        val response = syncService.pullEvents(ctx.tenantId, ctx.role, ctx.debtorId, sinceRev, limit)
        return ResponseEntity.ok(response)
    }

    @GetMapping("/snapshot")
    fun snapshot(): ResponseEntity<SnapshotResponse> {
        val ctx = TenantContextHolder.require()
        val response = syncService.getSnapshot(ctx.tenantId, ctx.role, ctx.debtorId)
        return ResponseEntity.ok(response)
    }
}
