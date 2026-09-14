package `in`.saajhakhata.security.tenant

import `in`.saajhakhata.security.jwt.AuthenticatedUser
import java.util.UUID

/**
 * Thread-bound security context representing the authenticated user within an active tenant scope.
 * References: docs/design.md (§7, §12, §24)
 */
data class TenantSecurityContext(
    val user: AuthenticatedUser,
    val tenantId: UUID,
    val role: String,
    val debtorId: UUID? = null
)

object TenantContextHolder {
    private val contextHolder = ThreadLocal<TenantSecurityContext>()

    fun set(context: TenantSecurityContext) {
        contextHolder.set(context)
    }

    fun get(): TenantSecurityContext? {
        return contextHolder.get()
    }

    fun require(): TenantSecurityContext {
        return contextHolder.get()
            ?: throw IllegalStateException("No active tenant context found for thread")
    }

    fun clear() {
        contextHolder.remove()
    }
}
