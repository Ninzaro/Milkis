package `in`.saajhakhata.api.link

import `in`.saajhakhata.api.common.ApiErrorResponse
import `in`.saajhakhata.persist.entity.MembershipEntity
import `in`.saajhakhata.persist.repository.DebtorRepository
import `in`.saajhakhata.persist.repository.MembershipRepository
import `in`.saajhakhata.persist.repository.TenantRepository
import `in`.saajhakhata.security.guard.RoleGuard
import `in`.saajhakhata.security.jwt.AuthenticatedUser
import `in`.saajhakhata.security.jwt.RoleClaim
import `in`.saajhakhata.security.tenant.TenantContextHolder
import jakarta.servlet.http.HttpServletRequest
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import java.time.Instant
import java.util.UUID
import org.springframework.core.io.ClassPathResource
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException

/** Exactly one of the two. */
data class LinkTargetRequest(
    val debtor_id: UUID? = null,
    val helper_id: UUID? = null
)

data class LinkResponse(
    val url: String,
    val expires_at: Instant,
    val dairy_name: String,
    val phones_connected: Int
)

data class RedeemLinkRequest(
    @field:NotBlank(message = "code is required")
    val code: String,
    @field:NotBlank(message = "device_id is required")
    val device_id: String
)

data class AcceptLinkRequest(
    @field:NotBlank(message = "code is required")
    val code: String
)

data class JoinedResponse(
    val access_token: String,
    val refresh_token: String?, // null when the phone keeps the one it has
    val roles: List<RoleClaim>,
    val joined: RoleClaim
)

@RestController
class LoginLinkController(
    private val loginLinkService: LoginLinkService,
    private val roleGuard: RoleGuard,
    private val debtorRepository: DebtorRepository,
    private val membershipRepository: MembershipRepository,
    private val tenantRepository: TenantRepository
) {
    private val page = ClassPathResource("join.html").inputStream.use { it.readBytes().toString(Charsets.UTF_8) }

    /** What the link shows in a browser: one button that opens the app. */
    @GetMapping("/j", produces = ["text/html;charset=UTF-8"])
    fun joinPage(): ResponseEntity<String> =
        ResponseEntity.ok().contentType(MediaType("text", "html", Charsets.UTF_8)).body(page)

    @PostMapping("/v1/links")
    fun create(@RequestBody req: LinkTargetRequest): ResponseEntity<LinkResponse> {
        val membership = target(req)
        val link = loginLinkService.create(membership, TenantContextHolder.require().user.userId)
        return ResponseEntity.status(HttpStatus.CREATED).body(
            LinkResponse(
                url = link.url,
                expires_at = link.expiresAt,
                dairy_name = tenantRepository.findById(membership.tenantId).orElseThrow().name,
                phones_connected = link.phonesConnected
            )
        )
    }

    @PostMapping("/v1/links/cancel")
    fun cancel(@RequestBody req: LinkTargetRequest): ResponseEntity<Void> {
        loginLinkService.cancel(target(req), TenantContextHolder.require().user.userId)
        return ResponseEntity.noContent().build()
    }

    @PostMapping("/v1/auth/link")
    fun redeem(@Valid @RequestBody req: RedeemLinkRequest): ResponseEntity<JoinedResponse> {
        val (tokens, joined) = loginLinkService.redeem(req.code, req.device_id)
        return ResponseEntity.ok(JoinedResponse(tokens.accessToken, tokens.refreshToken, tokens.roles, joined))
    }

    @PostMapping("/v1/links/accept")
    fun accept(@Valid @RequestBody req: AcceptLinkRequest, request: HttpServletRequest): ResponseEntity<JoinedResponse> {
        val user = request.getAttribute("authenticatedUser") as AuthenticatedUser
        val (accessToken, roles, joined) = loginLinkService.accept(req.code, user)
        return ResponseEntity.ok(JoinedResponse(accessToken, null, roles, joined))
    }

    @ExceptionHandler(LinkRefusedException::class)
    fun handleRefused(ex: LinkRefusedException): ResponseEntity<ApiErrorResponse> =
        ResponseEntity.status(ex.status).body(ApiErrorResponse(ex.errorCode, ex.message.orEmpty()))

    private fun target(req: LinkTargetRequest): MembershipEntity {
        roleGuard.requireOwner()
        val tenantId = TenantContextHolder.require().tenantId
        val (membershipId, role) = when {
            req.debtor_id != null && req.helper_id == null ->
                debtorRepository.findByTenantIdAndId(tenantId, req.debtor_id)?.primaryMembershipId to "HOUSEHOLD"
            req.helper_id != null && req.debtor_id == null -> req.helper_id to "HELPER"
            else -> throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Send either debtor_id or helper_id")
        }
        return membershipId?.let { membershipRepository.findById(it).orElse(null) }
            ?.takeIf { it.tenantId == tenantId && it.role == role && it.status == "ACTIVE" }
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "No such household or helper")
    }
}
