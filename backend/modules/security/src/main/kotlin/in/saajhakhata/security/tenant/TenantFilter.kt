package `in`.saajhakhata.security.tenant

import `in`.saajhakhata.security.jwt.JwtService
import com.fasterxml.jackson.databind.ObjectMapper
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import java.util.UUID
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter

/**
 * Enforces JWT authentication, Redis denylist verification, and X-Tenant-Id scoping.
 * References: docs/design.md (§7, §12, §22, §24)
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
class TenantFilter(
    private val jwtService: JwtService,
    private val objectMapper: ObjectMapper
) : OncePerRequestFilter() {

    override fun shouldNotFilter(request: HttpServletRequest): Boolean {
        val path = request.requestURI
        val method = request.method

        // Exempt public paths
        if (path.startsWith("/health") || path.startsWith("/actuator") || path.startsWith("/v1/auth") || path.startsWith("/hooks") || path == "/j") {
            return true
        }

        // Exempt POST /v1/tenants from tenant filter (user creates a new tenant)
        if (path == "/v1/tenants" && method.equals("POST", ignoreCase = true)) {
            return false // We filter it for JWT auth, but exempt from X-Tenant-Id
        }

        return false
    }

    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain
    ) {
        val path = request.requestURI
        val method = request.method

        // 1. Extract Bearer token
        val authHeader = request.getHeader("Authorization")
        if (authHeader.isNullOrBlank() || !authHeader.startsWith("Bearer ", ignoreCase = true)) {
            sendError(response, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Missing or invalid Authorization header")
            return
        }

        val token = authHeader.substringAfter("Bearer ").trim()
        val user = jwtService.parseAccessToken(token)
        if (user == null) {
            sendError(response, HttpStatus.UNAUTHORIZED, "INVALID_TOKEN", "Access token is invalid, expired, or denylisted")
            return
        }

        // Request attribute for downstream handlers (e.g. GET /me or POST /tenants)
        request.setAttribute("authenticatedUser", user)

        // 2. Paths that require JWT but do NOT require X-Tenant-Id
        if (path == "/v1/me" || path == "/v1/links/accept" || (path == "/v1/tenants" && method.equals("POST", ignoreCase = true))) {
            try {
                filterChain.doFilter(request, response)
            } finally {
                TenantContextHolder.clear()
            }
            return
        }

        // 3. Enforce X-Tenant-Id header on all other /v1/** requests
        val tenantHeader = request.getHeader("X-Tenant-Id")
        if (tenantHeader.isNullOrBlank()) {
            sendError(response, HttpStatus.FORBIDDEN, "TENANT_HEADER_REQUIRED", "X-Tenant-Id header is required")
            return
        }

        val tenantId: UUID = try {
            UUID.fromString(tenantHeader.trim())
        } catch (e: IllegalArgumentException) {
            sendError(response, HttpStatus.BAD_REQUEST, "INVALID_TENANT_ID", "X-Tenant-Id must be a valid UUID")
            return
        }

        // 4. Verify that tenantId is in the token's active roles
        val matchingRole = user.roles.firstOrNull { it.tenant_id.equals(tenantId.toString(), ignoreCase = true) }
        if (matchingRole == null) {
            sendError(response, HttpStatus.FORBIDDEN, "TENANT_FORBIDDEN", "User has no active membership in tenant $tenantId")
            return
        }

        val debtorId: UUID? = if (matchingRole.role == "HOUSEHOLD") {
            matchingRole.debtor_id?.let {
                try { UUID.fromString(it) } catch (e: Exception) { null }
            }
        } else null

        // 5. Establish TenantSecurityContext
        val context = TenantSecurityContext(
            user = user,
            tenantId = tenantId,
            role = matchingRole.role,
            debtorId = debtorId
        )

        try {
            TenantContextHolder.set(context)
            filterChain.doFilter(request, response)
        } finally {
            TenantContextHolder.clear()
        }
    }

    private fun sendError(response: HttpServletResponse, status: HttpStatus, error: String, message: String) {
        response.status = status.value()
        response.contentType = MediaType.APPLICATION_JSON_VALUE
        response.characterEncoding = "UTF-8"

        val body = mapOf(
            "error" to error,
            "message" to message
        )
        response.writer.write(objectMapper.writeValueAsString(body))
    }
}
