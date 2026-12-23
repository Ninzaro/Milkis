package `in`.saajhakhata.api.sync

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
