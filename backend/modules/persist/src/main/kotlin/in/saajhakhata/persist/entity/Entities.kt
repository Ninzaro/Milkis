package `in`.saajhakhata.persist.entity

import com.fasterxml.jackson.databind.PropertyNamingStrategies
import com.fasterxml.jackson.databind.annotation.JsonNaming
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import org.springframework.data.annotation.Id
import org.springframework.data.relational.core.mapping.Column
import org.springframework.data.relational.core.mapping.Table

@Table("app_user")
data class AppUserEntity(
    @Id val id: UUID,
    val phone: String?, // only a number proven by a code; a typed number never goes here
    @Column("created_at") val createdAt: Instant,
    @Column("updated_at") val updatedAt: Instant,
    @Column("firebase_uid") val firebaseUid: String? = null
)

@Table("tenant")
data class TenantEntity(
    @Id val id: UUID,
    val name: String,
    val vertical: String = "milk",
    @Column("sync_rev") val syncRev: Long = 0,
    @Column("helper_can_cash") val helperCanCash: Boolean = true,
    val status: String = "ACTIVE", // ACTIVE, TOMBSTONE, PURGED
    @Column("tombstone_until") val tombstoneUntil: Instant? = null,
    @Column("purged_at") val purgedAt: Instant? = null,
    @Column("created_at") val createdAt: Instant,
    @Column("updated_at") val updatedAt: Instant
)

@Table("membership")
data class MembershipEntity(
    @Id val id: UUID,
    @Column("tenant_id") val tenantId: UUID,
    @Column("user_id") val userId: UUID?,
    val phone: String?,
    val role: String,
    val status: String = "ACTIVE",
    @Column("created_at") val createdAt: Instant,
    @Column("updated_at") val updatedAt: Instant
)

@Table("debtor")
data class DebtorEntity(
    @Id val id: UUID,
    @Column("tenant_id") val tenantId: UUID,
    @Column("primary_membership_id") val primaryMembershipId: UUID,
    val name: String,
    @Column("route_seq") val routeSeq: Int = 0,
    val address: String? = null,
    val notes: String? = null,
    @Column("created_at") val createdAt: Instant,
    @Column("updated_at") val updatedAt: Instant
)

@Table("item")
data class ItemEntity(
    @Id val id: UUID,
    @Column("tenant_id") val tenantId: UUID,
    val sku: String,
    val name: String,
    @Column("unit_code") val unitCode: String,
    @Column("step_milli") val stepMilli: Long,
    @Column("max_qty_milli") val maxQtyMilli: Long = 1_000_000_000L,
    @Column("always_on_route") val alwaysOnRoute: Boolean = false,
    val aliases: List<String> = emptyList(),
    @Column("qty_precision") val qtyPrecision: Int = 0,
    @Column("default_rate_paise") val defaultRatePaise: Long,
    @Column("created_at") val createdAt: Instant,
    @Column("updated_at") val updatedAt: Instant
)

@Table("debtor_item")
data class DebtorItemEntity(
    @Id val id: UUID,
    @Column("tenant_id") val tenantId: UUID,
    @Column("debtor_id") val debtorId: UUID,
    @Column("item_id") val itemId: UUID,
    @Column("default_qty_milli") val defaultQtyMilli: Long = 0,
    @Column("rate_paise") val ratePaise: Long,
    @Column("created_at") val createdAt: Instant,
    @Column("updated_at") val updatedAt: Instant
)

// Sent to the phones as a sync payload, which they read in snake_case
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy::class)
@Table("ledger_entry")
data class LedgerEntryEntity(
    @Id val id: UUID,
    @Column("tenant_id") val tenantId: UUID,
    @Column("debtor_id") val debtorId: UUID,
    @Column("item_id") val itemId: UUID,
    @Column("service_date") val serviceDate: LocalDate,
    @Column("qty_milli") val qtyMilli: Long,
    @Column("rate_paise") val ratePaise: Long,
    @Column("amount_paise") val amountPaise: Long,
    @Column("confirm_state") val confirmState: String,
    @Column("auto_confirm_at") val autoConfirmAt: Instant,
    @Column("dispute_until") val disputeUntil: Instant,
    @Column("confirmed_via") val confirmedVia: String? = null,
    @Column("dispute_count") val disputeCount: Int = 0,
    @Column("supersedes_id") val supersedesId: UUID? = null,
    @Column("recorder_user_id") val recorderUserId: UUID,
    @Column("recorder_role") val recorderRole: String,
    @Column("client_uuid") val clientUuid: UUID,
    @Column("row_version") val rowVersion: Int = 1,
    @Column("created_at") val createdAt: Instant,
    @Column("updated_at") val updatedAt: Instant
)

@Table("mutation_ack")
data class MutationAckEntity(
    @Column("tenant_id") val tenantId: UUID,
    @Column("client_uuid") val clientUuid: UUID,
    @Column("mutation_type") val mutationType: String,
    @Column("service_date") val serviceDate: LocalDate? = null,
    @Column("payload_hash") val payloadHash: String,
    val result: String,
    @Column("server_id") val serverId: UUID? = null,
    @Column("created_at") val createdAt: Instant
)

@Table("sync_event")
data class SyncEventEntity(
    @Column("tenant_id") val tenantId: UUID,
    val rev: Long,
    @Column("debtor_id") val debtorId: UUID? = null,
    val visibility: String,
    val op: String,
    @Column("row_pk") val rowPk: UUID,
    val payload: String,
    @Column("created_at") val createdAt: Instant
)

// Sent to the phones as a sync payload, which they read in snake_case
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy::class)
@Table("payment")
data class PaymentEntity(
    @Id val id: UUID,
    @Column("tenant_id") val tenantId: UUID,
    @Column("debtor_id") val debtorId: UUID,
    @Column("amount_paise") val amountPaise: Long,
    val status: String,
    val method: String,
    @Column("idempotency_key") val idempotencyKey: String? = null,
    @Column("client_uuid") val clientUuid: UUID? = null,
    val gateway: String? = null,
    @Column("gateway_link_id") val gatewayLinkId: String? = null,
    @Column("gateway_payment_id") val gatewayPaymentId: String? = null,
    @Column("short_url") val shortUrl: String? = null,
    @Column("collected_by_user_id") val collectedByUserId: UUID? = null,
    val note: String? = null,
    @Column("posted_at") val postedAt: Instant? = null,
    @Column("created_at") val createdAt: Instant,
    @Column("updated_at") val updatedAt: Instant
)

@Table("device_session")
data class DeviceSessionEntity(
    @Id val id: UUID,
    @Column("user_id") val userId: UUID,
    @Column("device_id") val deviceId: String,
    @Column("family_id") val familyId: UUID,
    @Column("refresh_token_hash") val refreshTokenHash: String,
    val status: String, // ACTIVE, USED, REVOKED
    @Column("expires_at") val expiresAt: Instant,
    @Column("created_at") val createdAt: Instant,
    @Column("updated_at") val updatedAt: Instant
)

@Table("plan")
data class PlanEntity(
    @Id val id: String,
    val name: String,
    @Column("price_paise") val pricePaise: Long,
    @Column("interval_unit") val intervalUnit: String,
    @Column("gst_inclusive") val gstInclusive: Boolean = true,
    @Column("max_households") val maxHouseholds: Int,
    @Column("max_helpers") val maxHelpers: Int = 1,
    @Column("created_at") val createdAt: Instant
)

@Table("subscription")
data class SubscriptionEntity(
    @Id val id: UUID,
    @Column("tenant_id") val tenantId: UUID,
    @Column("plan_id") val planId: String,
    val status: String, // TRIAL, ACTIVE, PAST_DUE, EXPIRED, CANCELLED
    @Column("trial_ends_at") val trialEndsAt: Instant? = null,
    @Column("current_period_ends_at") val currentPeriodEndsAt: Instant,
    @Column("razorpay_sub_id") val razorpaySubId: String? = null,
    @Column("created_at") val createdAt: Instant,
    @Column("updated_at") val updatedAt: Instant
)

@Table("audit_event")
data class AuditEventEntity(
    @Id val id: UUID,
    @Column("tenant_id") val tenantId: UUID,
    @Column("actor_user_id") val actorUserId: UUID,
    @Column("actor_role") val actorRole: String,
    val action: String,
    @Column("entity_type") val entityType: String,
    @Column("entity_id") val entityId: UUID,
    val details: String? = null,
    @Column("created_at") val createdAt: Instant
)

// Sent to the phones as a sync payload, which they read in snake_case
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy::class)
@Table("intent")
data class IntentEntity(
    @Id val id: UUID,
    @Column("tenant_id") val tenantId: UUID,
    @Column("debtor_id") val debtorId: UUID,
    @Column("item_id") val itemId: UUID,
    @Column("service_date") val serviceDate: LocalDate,
    @Column("qty_milli") val qtyMilli: Long,
    val source: String = "APP", // APP, WHATSAPP
    @Column("created_at") val createdAt: Instant,
    @Column("updated_at") val updatedAt: Instant
)

// Sent to the phones as a sync payload, which they read in snake_case
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy::class)
@Table("skip_window")
data class SkipWindowEntity(
    @Id val id: UUID,
    @Column("tenant_id") val tenantId: UUID,
    @Column("debtor_id") val debtorId: UUID,
    @Column("from_date") val fromDate: LocalDate,
    @Column("to_date") val toDate: LocalDate,
    val note: String? = null,
    @Column("created_by") val createdBy: UUID,
    @Column("created_at") val createdAt: Instant,
    @Column("updated_at") val updatedAt: Instant
)

@Table("user_device_token")
data class UserDeviceTokenEntity(
    @Id val id: UUID,
    @Column("user_id") val userId: UUID,
    @Column("device_id") val deviceId: String,
    @Column("fcm_token") val fcmToken: String,
    @Column("created_at") val createdAt: Instant,
    @Column("updated_at") val updatedAt: Instant
)

@Table("gateway_event")
data class GatewayEventEntity(
    @Id val id: UUID,
    val gateway: String,
    @Column("event_type") val eventType: String,
    @Column("event_id") val eventId: String,
    val payload: String,
    @Column("processed_at") val processedAt: Instant? = null,
    @Column("created_at") val createdAt: Instant
)

data class DebtorBalance(
    @Column("debtor_id") val debtorId: UUID,
    @Column("balance_paise") val balancePaise: Long
)

@Table("login_link")
data class LoginLinkEntity(
    @Id val id: UUID,
    @Column("tenant_id") val tenantId: UUID,
    @Column("membership_id") val membershipId: UUID,
    @Column("token_hash") val tokenHash: String,
    @Column("expires_at") val expiresAt: Instant,
    @Column("used_by") val usedBy: UUID? = null,
    @Column("used_device_id") val usedDeviceId: String? = null,
    @Column("used_at") val usedAt: Instant? = null,
    @Column("revoked_at") val revokedAt: Instant? = null,
    @Column("created_at") val createdAt: Instant
)
