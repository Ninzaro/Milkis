package `in`.saajhakhata.api.common

import `in`.saajhakhata.api.debtor.DebtorRefusedException
import `in`.saajhakhata.security.guard.ForbiddenRoleException
import `in`.saajhakhata.security.guard.PlanLimitExceededException
import `in`.saajhakhata.security.guard.SecurityRuleException
import `in`.saajhakhata.security.guard.SubscriptionExpiredException
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice

data class ApiErrorResponse(
    val error: String,
    val message: String
)

@RestControllerAdvice
class GlobalExceptionHandler {

    @ExceptionHandler(ForbiddenRoleException::class)
    fun handleForbiddenRole(ex: ForbiddenRoleException): ResponseEntity<ApiErrorResponse> {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(
            ApiErrorResponse(error = ex.errorCode, message = ex.message ?: "Forbidden role")
        )
    }

    @ExceptionHandler(PlanLimitExceededException::class)
    fun handlePlanLimit(ex: PlanLimitExceededException): ResponseEntity<ApiErrorResponse> {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(
            ApiErrorResponse(error = ex.errorCode, message = ex.message ?: "Plan limit exceeded")
        )
    }

    @ExceptionHandler(SubscriptionExpiredException::class)
    fun handleSubscriptionExpired(ex: SubscriptionExpiredException): ResponseEntity<ApiErrorResponse> {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(
            ApiErrorResponse(error = ex.errorCode, message = ex.message ?: "Subscription expired")
        )
    }

    @ExceptionHandler(DebtorRefusedException::class)
    fun handleDebtorRefused(ex: DebtorRefusedException): ResponseEntity<ApiErrorResponse> {
        val status = if (ex.errorCode == "PHONE_EXISTS") HttpStatus.CONFLICT else HttpStatus.BAD_REQUEST
        return ResponseEntity.status(status).body(
            ApiErrorResponse(error = ex.errorCode, message = ex.message ?: "Household refused")
        )
    }

    @ExceptionHandler(SecurityRuleException::class)
    fun handleSecurityRule(ex: SecurityRuleException): ResponseEntity<ApiErrorResponse> {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(
            ApiErrorResponse(error = ex.errorCode, message = ex.message ?: "Security rule violation")
        )
    }
}
