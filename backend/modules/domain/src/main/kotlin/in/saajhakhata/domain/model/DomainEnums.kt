package `in`.saajhakhata.domain.model

/**
 * State machine states for a LedgerEntry line item.
 * References: docs/design.md (§8, §23).
 */
enum class ConfirmState(val isBilled: Boolean) {
    PENDING_CONFIRM(isBilled = true),
    CONFIRMED(isBilled = true),
    AUTO_CONFIRMED(isBilled = true),
    DISPUTED(isBilled = true),
    LOCKED(isBilled = true),
    VOIDED(isBilled = false),
    SUPERSEDED(isBilled = false);

    val isTerminal: Boolean
        get() = this in setOf(LOCKED, VOIDED, SUPERSEDED)
}

/**
 * Audit mechanism through which confirmation occurred.
 */
enum class ConfirmedVia {
    TAP,
    WA,
    AUTO,
    VENDOR_REJECT
}

/**
 * User membership role within a tenant.
 */
enum class Role {
    OWNER,
    HELPER,
    HOUSEHOLD
}

/**
 * Offline mutation types pushed from Android clients.
 */
enum class MutationType {
    ENTRY_ACTUAL,
    SKIP_UPSERT,
    SKIP_DELETE,
    INTENT_UPSERT,
    PAYMENT_CASH,
    ENTRY_CONFIRM,
    ENTRY_DISPUTE
}

/**
 * Server execution result of a client mutation.
 */
enum class MutationResultStatus {
    APPLIED,
    DUPLICATE,
    CONFLICT,
    REJECTED
}

/**
 * Payment processing states.
 */
enum class PaymentStatus {
    LINK_OPEN,
    FAILED,
    POSTED,
    VOID_LINK
}

/**
 * Methods for settling ledger dues.
 */
enum class PaymentMethod {
    CASH,
    UPI_GATEWAY,
    REFUND
}

/**
 * Visibility scope for incremental sync events.
 */
enum class SyncVisibility {
    TENANT,
    DEBTOR
}

/**
 * Change operation code for sync events.
 */
enum class SyncOp(val defaultVisibility: SyncVisibility) {
    UPSERT_ITEM(SyncVisibility.TENANT),
    UPSERT_TENANT_SETTINGS(SyncVisibility.TENANT),
    UPSERT_ENTRY(SyncVisibility.DEBTOR),
    SUPERSEDE_ENTRY(SyncVisibility.DEBTOR),
    VOID_ENTRY(SyncVisibility.DEBTOR),
    UPSERT_PAYMENT(SyncVisibility.DEBTOR),
    UPSERT_SKIP(SyncVisibility.DEBTOR),
    DELETE_SKIP(SyncVisibility.DEBTOR),
    UPSERT_INTENT(SyncVisibility.DEBTOR),
    UPSERT_DEBTOR(SyncVisibility.DEBTOR)
}
