package `in`.saajhakhata.api.route

import `in`.saajhakhata.security.guard.RoleGuard
import `in`.saajhakhata.security.tenant.TenantContextHolder
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeParseException

@RestController
@RequestMapping("/v1/route")
class RouteController(
    private val routeService: RouteService,
    private val roleGuard: RoleGuard
) {
    private val istZone = ZoneId.of("Asia/Kolkata")

    @GetMapping("/{service_date}")
    fun getRoute(
        @PathVariable("service_date") serviceDateParam: String,
        @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false) ifNoneMatch: String?
    ): ResponseEntity<RouteResponse> {
        // Only OWNER and HELPER can view route (§7, §22)
        roleGuard.requireVendor()
        val ctx = TenantContextHolder.require()

        val serviceDate = if (serviceDateParam.equals("today", ignoreCase = true)) {
            ZonedDateTime.now(istZone).toLocalDate()
        } else {
            try {
                LocalDate.parse(serviceDateParam)
            } catch (e: DateTimeParseException) {
                return ResponseEntity.badRequest().build()
            }
        }

        val (routeResponse, etag) = routeService.getRoute(ctx.tenantId, serviceDate)

        if (!ifNoneMatch.isNullOrBlank() && ifNoneMatch.trim() == etag) {
            return ResponseEntity.status(HttpStatus.NOT_MODIFIED)
                .eTag(etag)
                .build()
        }

        return ResponseEntity.ok()
            .eTag(etag)
            .body(routeResponse)
    }

    @GetMapping
    fun getTodayRoute(
        @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false) ifNoneMatch: String?
    ): ResponseEntity<RouteResponse> {
        return getRoute("today", ifNoneMatch)
    }
}
