package `in`.saajhakhata.api

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import `in`.saajhakhata.api.notify.PushNotificationService
import `in`.saajhakhata.api.notify.RecordingFcmClient
import `in`.saajhakhata.domain.id.UuidV7
import `in`.saajhakhata.persist.entity.PaymentEntity
import `in`.saajhakhata.persist.repository.DebtorRepository
import `in`.saajhakhata.persist.repository.IntentRepository
import `in`.saajhakhata.persist.repository.LedgerEntryRepository
import `in`.saajhakhata.persist.repository.LoginLinkRepository
import `in`.saajhakhata.persist.repository.MembershipRepository
import `in`.saajhakhata.persist.repository.PaymentRepository
import `in`.saajhakhata.persist.repository.SubscriptionRepository
import `in`.saajhakhata.persist.repository.TenantRepository
import `in`.saajhakhata.persist.repository.UserDeviceTokenRepository
import `in`.saajhakhata.security.otp.FirebaseIdentity
import `in`.saajhakhata.security.otp.FirebaseTokenVerifier
import `in`.saajhakhata.security.otp.MockOtpSender
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Primary
import org.springframework.http.MediaType
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.testcontainers.containers.PostgreSQLContainer

/**
 * The whole path on a real, migrated Postgres: log in, open a dairy, add a home, record milk and cash,
 * and read it all back the way the phones do. Every other API test mocks the database.
 */
@SpringBootTest(
    properties = [
        "saajhakhata.jwt.secret=test-only-jwt-secret-at-least-32-bytes-long",
        "saajhakhata.auth.otp-provider=mock",
        "saajha.razorpay.webhook-secret=test_razorpay_webhook_secret",
        "saajha.whatsapp.app-secret=test_whatsapp_app_secret"
    ]
)
@AutoConfigureMockMvc
class RealDatabaseFlowTest {

    companion object {
        private val postgres = PostgreSQLContainer("postgres:16-alpine").apply { start() }
        private val phoneCounter = AtomicInteger(0)

        @JvmStatic
        @DynamicPropertySource
        fun datasource(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.url") { postgres.jdbcUrl }
            registry.add("spring.datasource.username") { postgres.username }
            registry.add("spring.datasource.password") { postgres.password }
        }
    }

    @TestConfiguration
    class Notifications {
        @Bean
        @Primary
        fun recordingFcmClient() = RecordingFcmClient()
    }

    @Autowired private lateinit var mvc: MockMvc
    @Autowired private lateinit var fcm: RecordingFcmClient
    @Autowired private lateinit var deviceTokens: UserDeviceTokenRepository
    @Autowired private lateinit var links: LoginLinkRepository
    @Autowired private lateinit var push: PushNotificationService
    @MockitoBean private lateinit var firebase: FirebaseTokenVerifier
    @Autowired private lateinit var json: ObjectMapper
    @Autowired private lateinit var otpSender: MockOtpSender
    @Autowired private lateinit var tenants: TenantRepository
    @Autowired private lateinit var memberships: MembershipRepository
    @Autowired private lateinit var debtors: DebtorRepository
    @Autowired private lateinit var ledger: LedgerEntryRepository
    @Autowired private lateinit var intents: IntentRepository
    @Autowired private lateinit var payments: PaymentRepository
    @Autowired private lateinit var subscriptions: SubscriptionRepository

    private val today = LocalDate.now(ZoneId.of("Asia/Kolkata"))
    private val debtorId = UuidV7.newId()
    private lateinit var homePhone: String
    private lateinit var ownerToken: String
    private lateinit var tenantId: UUID
    private lateinit var milkId: String

    private fun nextPhone() = "+9198765%05d".format(phoneCounter.incrementAndGet())

    private fun call(request: MockHttpServletRequestBuilder, token: String?, body: Any? = null, expect: Int = 200): JsonNode {
        // Its own address, so the per-IP login limit does not add up across tests
        request.header("X-Forwarded-For", UUID.randomUUID().toString())
        if (token != null) request.header("Authorization", "Bearer $token")
        if (token != null && this::tenantId.isInitialized) request.header("X-Tenant-Id", tenantId.toString())
        if (body != null) request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body))
        val response = mvc.perform(request).andReturn().response
        assertThat(response.status).describedAs(response.contentAsString).isEqualTo(expect)
        return json.readTree(response.contentAsString.ifEmpty { "{}" })
    }

    private fun login(phone: String): JsonNode {
        val device = UUID.randomUUID().toString()
        call(post("/v1/auth/otp/start"), null, mapOf("phone" to phone, "device_id" to device))
        return call(
            post("/v1/auth/otp/verify"), null,
            mapOf("phone" to phone, "otp" to otpSender.lastSentOtps[phone], "device_id" to device)
        )
    }

    private fun mutation(type: String, payload: Map<String, Any?>, id: UUID = UuidV7.newId(), date: LocalDate? = null) =
        mapOf("client_uuid" to id, "mutation_type" to type, "service_date" to date, "payload" to payload)

    private fun push(vararg mutations: Map<String, Any?>, token: String = ownerToken): List<JsonNode> =
        call(post("/v1/sync/push"), token, mapOf("mutations" to mutations.toList()))["results"].toList()

    private fun newHome(id: UUID = debtorId, phone: String = homePhone) =
        mutation("DEBTOR_CREATE", mapOf("name" to "Meena Verma", "phone" to phone, "route_seq" to 7), id)

    private fun milk(qtyMilli: Long) = mutation(
        "ENTRY_ACTUAL",
        mapOf("debtor_id" to debtorId, "item_id" to milkId, "service_date" to today, "qty_milli" to qtyMilli),
        date = today
    )

    private fun sign(body: String, secret: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret.toByteArray(StandardCharsets.UTF_8), "HmacSHA256"))
        return mac.doFinal(body.toByteArray(StandardCharsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }

    private fun whatsapp(text: String) {
        val body = json.writeValueAsString(
            mapOf("entry" to listOf(mapOf("changes" to listOf(mapOf("value" to mapOf("messages" to listOf(
                mapOf("from" to homePhone.removePrefix("+"), "text" to mapOf("body" to text))
            )))))))
        )
        val status = mvc.perform(
            post("/hooks/whatsapp").contentType(MediaType.APPLICATION_JSON).content(body)
                .header("X-Hub-Signature-256", "sha256=" + sign(body, "test_whatsapp_app_secret"))
        ).andReturn().response.status
        assertThat(status).isEqualTo(200)
    }

    private fun razorpay(path: String, eventId: String, payload: Map<String, Any?>): String {
        val body = json.writeValueAsString(payload)
        val response = mvc.perform(
            post("/hooks/razorpay/$path").contentType(MediaType.APPLICATION_JSON).content(body)
                .header("X-Razorpay-Signature", sign(body, "test_razorpay_webhook_secret"))
                .header("X-Razorpay-Event-Id", eventId)
        ).andReturn().response
        assertThat(response.status).describedAs(response.contentAsString).isEqualTo(200)
        return json.readTree(response.contentAsString)["status"].asText()
    }

    @BeforeEach
    fun openDairy() {
        homePhone = nextPhone()
        val token = login(nextPhone())["access_token"].asText()
        val dairy = call(post("/v1/tenants"), token, mapOf("name" to "Ramesh Dairy"))
        ownerToken = dairy["access_token"].asText()
        tenantId = UUID.fromString(dairy["id"].asText())
        milkId = call(get("/v1/sync/snapshot"), ownerToken)["items"].first { it["sku"].asText() == "milk" }["id"].asText()
    }

    @Test
    fun `a home added offline, its milk and its cash reach the server once and come back to the phones`() {
        val batch = arrayOf(
            newHome(), milk(1500),
            mutation("PAYMENT_CASH", mapOf("debtor_id" to debtorId, "amount_paise" to 5000))
        )
        assertThat(push(*batch).map { it["result"].asText() }).containsOnly("APPLIED")
        // The same upload again, as after a lost reply
        assertThat(push(*batch).map { it["result"].asText() }).containsOnly("DUPLICATE")

        // Another phone of the dairy reads the changes. Field names must be the ones the app reads.
        val events = call(get("/v1/sync/pull?since_rev=0"), ownerToken)["events"].toList()
        val entry = events.single { it["op"].asText() == "UPSERT_ENTRY" }["payload"]
        assertThat(entry["debtor_id"].asText()).isEqualTo(debtorId.toString())
        assertThat(entry["item_id"].asText()).isEqualTo(milkId)
        assertThat(entry["service_date"].asText()).isEqualTo(today.toString())
        assertThat(entry["qty_milli"].asLong()).isEqualTo(1500)
        assertThat(entry["amount_paise"].asLong()).isEqualTo(9000)
        assertThat(entry["confirm_state"].asText()).isEqualTo("PENDING_CONFIRM")
        val payment = events.single { it["op"].asText() == "PAYMENT_POSTED" }["payload"]
        assertThat(payment["debtor_id"].asText()).isEqualTo(debtorId.toString())
        assertThat(payment["amount_paise"].asLong()).isEqualTo(5000)
        val home = events.single { it["op"].asText() == "UPSERT_DEBTOR" }["payload"]
        assertThat(home["name"].asText()).isEqualTo("Meena Verma")
        assertThat(home["route_seq"].asInt()).isEqualTo(7)
        assertThat(home["phone"].asText()).isEqualTo(homePhone)

        // A new phone starts from a snapshot: 90 rupees of milk less 50 paid
        val debtor = call(get("/v1/sync/snapshot"), ownerToken)["debtors"].single()
        assertThat(debtor["balance_paise"].asLong()).isEqualTo(4000)
        assertThat(debtor["phone"].asText()).isEqualTo(homePhone)
        val oldPayment = call(get("/v1/sync/snapshot"), ownerToken)["payments"].single()
        assertThat(oldPayment["amount_paise"].asLong()).isEqualTo(5000)
        assertThat(Instant.parse(oldPayment["posted_at"].asText())).isBefore(Instant.now())

        // The household logs in and sees its own page
        val household = login(homePhone)
        assertThat(household["roles"].single()["debtor_id"].asText()).isEqualTo(debtorId.toString())
        val page = call(get("/v1/sync/snapshot"), household["access_token"].asText())
        assertThat(page["entries"].single()["amount_paise"].asLong()).isEqualTo(9000)
        assertThat(page["payments"].single()["amount_paise"].asLong()).isEqualTo(5000)
        assertThat(page["debtors"].single()["balance_paise"].asLong()).isEqualTo(4000)
    }

    private fun cancel(entryId: Any, id: UUID = UuidV7.newId()) = mutation(
        "ENTRY_VOID", mapOf("debtor_id" to debtorId, "entry_id" to entryId, "service_date" to today), id, today
    )

    private fun helperToken(): String {
        val phone = nextPhone()
        memberships.insert(UuidV7.newId(), tenantId, null, phone, "HELPER", "ACTIVE", Instant.now(), Instant.now())
        return login(phone)["access_token"].asText()
    }

    private fun due() = call(get("/v1/sync/snapshot"), ownerToken)["debtors"].single()["balance_paise"].asLong()

    @Test
    fun `a cancelled delivery leaves the bill, even after the home confirmed it`() {
        // Recorded and cancelled before the first sync: the phone knows the entry only by its own id
        val first = milk(1500)
        assertThat(push(newHome(), first, cancel(first["client_uuid"]!!)).map { it["result"].asText() }).containsOnly("APPLIED")
        assertThat(due()).isEqualTo(0)

        val entryId = push(milk(2000)).single()["server_id"].asText()
        val household = login(homePhone)["access_token"].asText()
        push(mutation("ENTRY_CONFIRM", mapOf("entry_id" to entryId)), token = household)
        assertThat(due()).isEqualTo(12000)

        // Neither a helper nor the home itself may cancel it
        for (token in listOf(helperToken(), household)) {
            assertThat(push(cancel(entryId), token = token).single()["error_code"].asText()).isEqualTo("FORBIDDEN")
        }
        assertThat(due()).isEqualTo(12000)

        val before = tenants.findById(tenantId).get().syncRev
        assertThat(push(cancel(entryId)).single()["confirm_state"].asText()).isEqualTo("VOIDED")
        assertThat(due()).isEqualTo(0)
        val event = call(get("/v1/sync/pull?since_rev=$before"), household)["events"].single()
        assertThat(event["op"].asText()).isEqualTo("VOID_ENTRY")
        assertThat(event["row_pk"].asText()).isEqualTo(entryId)
    }

    @Test
    fun `a home deleted offline is gone everywhere and its number can be used again`() {
        push(newHome(), milk(1500))
        fun delete() = mutation("DEBTOR_DELETE", mapOf("debtor_id" to debtorId))
        assertThat(push(delete(), token = helperToken()).single()["error_code"].asText()).isEqualTo("FORBIDDEN")

        val before = tenants.findById(tenantId).get().syncRev
        assertThat(push(delete()).single()["result"].asText()).isEqualTo("APPLIED")
        assertThat(push(delete()).single()["result"].asText()).isEqualTo("APPLIED")

        val events = call(get("/v1/sync/pull?since_rev=$before"), ownerToken)["events"]
        assertThat(events.single()["op"].asText()).isEqualTo("DELETE_DEBTOR")
        val snapshot = call(get("/v1/sync/snapshot"), ownerToken)
        assertThat(snapshot["debtors"]).isEmpty()
        assertThat(snapshot["entries"].map { it["confirm_state"].asText() }).containsOnly("VOIDED")

        assertThat(push(newHome(id = UuidV7.newId())).single()["result"].asText()).isEqualTo("APPLIED")
    }

    private fun holiday(from: LocalDate, to: LocalDate, home: UUID = debtorId) =
        mutation("SKIP_UPSERT", mapOf("debtor_id" to home, "from_date" to from, "to_date" to to, "note" to ""), date = from)

    private fun order(day: LocalDate, qtyMilli: Long) = mutation(
        "INTENT_UPSERT",
        mapOf("debtor_id" to debtorId, "item_id" to milkId, "service_date" to day, "qty_milli" to qtyMilli), date = day
    )

    @Test
    fun `a home's holiday and order reach the dairy's phones and can be taken back`() {
        val neighbour = UuidV7.newId()
        push(newHome(), newHome(neighbour, nextPhone()))
        val household = login(homePhone)["access_token"].asText()
        val tomorrow = today.plusDays(1)
        val before = tenants.findById(tenantId).get().syncRev

        val trip = holiday(tomorrow, today.plusDays(4))
        val sent = push(trip, order(tomorrow, 1000), order(tomorrow, 2500), token = household)
        assertThat(sent.map { it["result"].asText() }).containsOnly("APPLIED")
        // Under the id the phone gave it, so the phone does not show the holiday twice
        assertThat(sent.first()["server_id"].asText()).isEqualTo(trip["client_uuid"].toString())

        val events = call(get("/v1/sync/pull?since_rev=$before"), ownerToken)["events"].toList()
        val skip = events.single { it["op"].asText() == "UPSERT_SKIP" }["payload"]
        assertThat(skip["debtor_id"].asText()).isEqualTo(debtorId.toString())
        assertThat(skip["from_date"].asText()).isEqualTo(tomorrow.toString())
        assertThat(skip["to_date"].asText()).isEqualTo(today.plusDays(4).toString())
        assertThat(events.last { it["op"].asText() == "UPSERT_INTENT" }["payload"]["qty_milli"].asLong()).isEqualTo(2500)

        // A phone that starts fresh gets them too, but a neighbour's holiday is nobody else's business
        push(holiday(tomorrow, tomorrow, neighbour))
        val dairy = call(get("/v1/sync/snapshot"), ownerToken)
        assertThat(dairy["skips"]).hasSize(2)
        assertThat(dairy["intents"].single()["qty_milli"].asLong()).isEqualTo(2500)
        assertThat(call(get("/v1/sync/snapshot"), household)["skips"].single()["id"].asText())
            .isEqualTo(trip["client_uuid"].toString())

        // Taken back
        val after = tenants.findById(tenantId).get().syncRev
        val undo = push(
            mutation("SKIP_DELETE", mapOf("debtor_id" to debtorId, "skip_id" to trip["client_uuid"])),
            mutation("INTENT_DELETE", mapOf("debtor_id" to debtorId, "item_id" to milkId, "service_date" to tomorrow)),
            token = household
        )
        assertThat(undo.map { it["result"].asText() }).containsOnly("APPLIED")
        assertThat(call(get("/v1/sync/pull?since_rev=$after"), ownerToken)["events"].map { it["op"].asText() })
            .containsExactly("DELETE_SKIP", "DELETE_INTENT")

        // A home cannot end its neighbour's holiday, even by claiming it is its own
        val foreign = call(get("/v1/sync/snapshot"), ownerToken)["skips"].single()["id"].asText()
        val theft = push(mutation("SKIP_DELETE", mapOf("debtor_id" to debtorId, "skip_id" to foreign)), token = household)
        assertThat(theft.single()["error_code"].asText()).isEqualTo("FORBIDDEN")
    }

    @Test
    fun `a new price and a new product reach every phone of the dairy`() {
        push(newHome())
        val household = login(homePhone)["access_token"].asText()
        val before = tenants.findById(tenantId).get().syncRev
        call(put("/v1/items/$milkId"), ownerToken, mapOf("name" to "Milk", "step_milli" to 500, "default_rate_paise" to 6600))
        call(
            post("/v1/items"), ownerToken,
            mapOf("sku" to "ghee", "name" to "Ghee", "unit_code" to "kg", "step_milli" to 500, "default_rate_paise" to 70000),
            expect = 201
        )
        for (token in listOf(helperToken(), household)) {
            val items = call(get("/v1/sync/pull?since_rev=$before"), token)["events"].filter { it["op"].asText() == "UPSERT_ITEM" }
            assertThat(items.map { it["payload"]["default_rate_paise"].asLong() }).containsExactly(6600, 70000)
        }
    }

    @Test
    fun `the right person is notified about deliveries, disputes and cash`() {
        push(newHome())
        val household = login(homePhone)["access_token"].asText()
        val run = UUID.randomUUID()
        for ((token, name) in listOf(ownerToken to "owner", household to "home")) {
            call(post("/v1/devices/fcm-token"), token, mapOf("device_id" to "$name-$run", "fcm_token" to "$name-$run"))
        }
        fun expectPush(to: String, type: String, text: String) {
            val found = generateSequence { Thread.sleep(50) }.take(100).firstNotNullOfOrNull {
                fcm.sentMessages.firstOrNull { it.targetToken == "$to-$run" && it.data["type"] == type }
            }
            assertThat(found?.body).describedAs(type).contains(text)
        }

        val entryId = push(milk(1500)).single()["server_id"].asText()
        expectPush("home", "ACTUALS_PENDING_CONFIRM", "1.5 L")
        push(mutation("ENTRY_DISPUTE", mapOf("entry_id" to entryId, "reason" to "1 L only")), token = household)
        expectPush("owner", "DISPUTE_RAISED", "1 L only")
        push(mutation("PAYMENT_CASH", mapOf("debtor_id" to debtorId, "amount_paise" to 5000)), token = helperToken())
        expectPush("owner", "HELPER_CASH_POSTED", "50.00")
        expectPush("home", "PAYMENT_POSTED", "50.00")

        // Someone else logs in on the home's phone: its notifications stop
        call(post("/v1/devices/fcm-token"), ownerToken, mapOf("device_id" to "shared-$run", "fcm_token" to "home-$run"))
        assertThat(deviceTokens.findAllByUserIdIn(listOf(memberships.findAllByPhone(homePhone).single().userId!!))).isEmpty()
    }

    private fun google(uid: String): JsonNode {
        `when`(firebase.verifyToken(uid)).thenReturn(FirebaseIdentity(uid, null, "$uid@gmail.com", "Ramesh"))
        return call(post("/v1/auth/firebase/verify"), null, mapOf("id_token" to uid, "device_id" to UUID.randomUUID().toString()))
    }

    private fun newLink(target: Map<String, Any>): String =
        call(post("/v1/links"), ownerToken, target, 201)["url"].asText().substringAfter("/j#")

    private fun openLink(code: String, device: String = UUID.randomUUID().toString(), expect: Int = 200) =
        call(post("/v1/auth/link"), null, mapOf("code" to code, "device_id" to device), expect)

    private fun rolesAfterRefresh(session: JsonNode, device: String) =
        call(post("/v1/auth/refresh"), null, mapOf("refresh_token" to session["refresh_token"], "device_id" to device))["roles"].toList()

    @Test
    fun `an owner signs in with google alone and finds the same dairy again`() {
        val uid = "google-${UUID.randomUUID()}"
        val first = google(uid)
        assertThat(first["roles"]).isEmpty()
        val dairy = call(post("/v1/tenants"), first["access_token"].asText(), mapOf("name" to "Suresh Dairy"))

        val again = google(uid)["roles"].single()
        assertThat(again["tenant_id"].asText()).isEqualTo(dairy["id"].asText())
        assertThat(again["role"].asText()).isEqualTo("OWNER")
        assertThat(google("google-${UUID.randomUUID()}")["roles"]).isEmpty()
    }

    @Test
    fun `a link opens one home on one phone and stops when cancelled`() {
        push(newHome(), milk(1500))
        val target = mapOf("debtor_id" to debtorId)
        val code = newLink(target)
        val device = UUID.randomUUID().toString()

        val home = openLink(code, device)
        assertThat(home["joined"]["role"].asText()).isEqualTo("HOUSEHOLD")
        assertThat(home["joined"]["debtor_id"].asText()).isEqualTo(debtorId.toString())
        val homeToken = home["access_token"].asText()
        assertThat(call(get("/v1/sync/snapshot"), homeToken)["debtors"].single()["balance_paise"].asLong()).isEqualTo(9000)

        // Used up for every other phone. The same phone may repeat it, in case the answer was lost.
        assertThat(openLink(code, expect = 410)["error"].asText()).isEqualTo("LINK_NOT_VALID")
        openLink(code, device)

        // A second phone in the family gets its own link, and both are notified
        val second = openLink(newLink(target))["access_token"].asText()
        for ((token, name) in listOf(homeToken to "one", second to "two")) {
            call(post("/v1/devices/fcm-token"), token, mapOf("device_id" to name, "fcm_token" to "$name-$tenantId"))
        }
        push.sendPaymentReceipt(tenantId, debtorId, "₹10")
        assertThat(fcm.sentMessages.map { it.targetToken }).contains("one-$tenantId", "two-$tenantId")

        call(post("/v1/links"), homeToken, target, 403)
        call(post("/v1/links"), ownerToken, mapOf("debtor_id" to UuidV7.newId()), 404)
        call(post("/v1/links"), ownerToken, emptyMap<String, Any>(), 400)

        assertThat(rolesAfterRefresh(home, device)).hasSize(1)
        val unused = newLink(target)
        call(post("/v1/links/cancel"), ownerToken, target, 204)
        openLink(unused, expect = 410)
        openLink(code, device, 410)
        assertThat(call(get("/v1/me"), homeToken)["roles"]).isEmpty()
    }

    @Test
    fun `old and expired links do not work`() {
        push(newHome())
        val target = mapOf("debtor_id" to debtorId)
        val older = newLink(target)
        val newer = newLink(target)
        openLink(older, expect = 410)
        val stored = links.findAll().single { it.tenantId == tenantId && it.revokedAt == null }
        links.save(stored.copy(expiresAt = Instant.now().minusSeconds(1)))
        openLink(newer, expect = 410)
        openLink("x".repeat(43), expect = 410)
    }

    @Test
    fun `a logged in phone can add a home from another dairy but not from its own`() {
        push(newHome())
        val code = newLink(mapOf("debtor_id" to debtorId))
        val accept = mapOf("code" to code)
        assertThat(call(post("/v1/links/accept"), ownerToken, accept, 409)["error"].asText()).isEqualTo("ALREADY_MEMBER")

        val otherOwner = google("google-${UUID.randomUUID()}")["access_token"].asText()
        val withDairy = call(post("/v1/tenants"), otherOwner, mapOf("name" to "Other Dairy"))["access_token"].asText()
        val joined = call(post("/v1/links/accept"), withDairy, accept)
        assertThat(joined["roles"].map { it["role"].asText() }).containsExactlyInAnyOrder("OWNER", "HOUSEHOLD")
        assertThat(joined["joined"]["debtor_id"].asText()).isEqualTo(debtorId.toString())
        call(post("/v1/links/accept"), withDairy, accept) // repeated after a lost answer
    }

    @Test
    fun `a helper joins with a link and loses access when removed, even if added again`() {
        val helperPhone = nextPhone()
        subscriptions.save(subscriptions.findByTenantId(tenantId)!!.copy(planId = "khata", status = "ACTIVE"))
        val helper = call(post("/v1/helpers"), ownerToken, mapOf("phone" to helperPhone), 201)["id"].asText()
        val session = openLink(newLink(mapOf("helper_id" to helper)))
        assertThat(session["joined"]["role"].asText()).isEqualTo("HELPER")

        call(post("/v1/helpers/$helper/revoke"), ownerToken)
        call(post("/v1/links"), ownerToken, mapOf("helper_id" to helper), 404)
        call(post("/v1/helpers"), ownerToken, mapOf("phone" to helperPhone), 201)
        assertThat(call(get("/v1/me"), session["access_token"].asText())["roles"]).isEmpty()
    }

    @Test
    fun `the link page is public and holds no code`() {
        val response = mvc.perform(get("/j")).andReturn().response
        assertThat(response.status).isEqualTo(200)
        assertThat(response.contentType).startsWith("text/html")
        assertThat(response.contentAsString).contains("scheme=saajhakhata", "खाता खोलें")
    }

    @Test
    fun `adding the same home twice is refused and a retried add is not`() {
        val request = mapOf("id" to debtorId, "name" to "Meena Verma", "phone" to homePhone, "route_seq" to 1)
        assertThat(call(post("/v1/debtors"), ownerToken, request, 201)["id"].asText()).isEqualTo(debtorId.toString())
        // The reply was lost, so the phone sends the same home again, directly or through sync
        call(post("/v1/debtors"), ownerToken, request, 201)
        assertThat(push(newHome()).single()["result"].asText()).isEqualTo("APPLIED")

        val other = call(post("/v1/debtors"), ownerToken, request + ("id" to UuidV7.newId()), 409)
        assertThat(other["error"].asText()).isEqualTo("PHONE_EXISTS")
        val offline = push(newHome(id = UuidV7.newId())).single()
        assertThat(offline["result"].asText()).isEqualTo("REJECTED")
        assertThat(offline["error_code"].asText()).isEqualTo("PHONE_EXISTS")
        assertThat(debtors.countByTenantId(tenantId)).isEqualTo(1)
    }

    @Test
    fun `a home over the plan limit is refused and accepted after an upgrade`() {
        val now = Instant.now()
        repeat(40) {
            val membershipId = UuidV7.newId()
            memberships.insert(membershipId, tenantId, null, nextPhone(), "HOUSEHOLD", "ACTIVE", now, now)
            debtors.insert(UuidV7.newId(), tenantId, membershipId, "Home $it", it, null, null, now, now)
        }
        val refused = push(newHome()).single()
        assertThat(refused["result"].asText()).isEqualTo("REJECTED")
        assertThat(refused["error_code"].asText()).isEqualTo("PLAN_LIMIT")

        subscriptions.save(subscriptions.findByTenantId(tenantId)!!.copy(planId = "khata", status = "ACTIVE"))
        assertThat(push(newHome()).single()["result"].asText()).isEqualTo("APPLIED")
    }

    @Test
    fun `whatsapp answers use the dairy's own counter and the milk item`() {
        push(newHome(), milk(1500))
        val before = tenants.findById(tenantId).get().syncRev

        whatsapp("हाँ")
        assertThat(ledger.findRecentForDebtor(tenantId, debtorId, today).single().confirmState).isEqualTo("CONFIRMED")
        val pulled = call(get("/v1/sync/pull?since_rev=$before"), ownerToken)
        assertThat(pulled["latest_rev"].asLong()).isEqualTo(before + 1)

        whatsapp("2L")
        whatsapp("3L")
        val intent = intents.findAllByTenantIdAndDebtorId(tenantId, debtorId).single()
        assertThat(intent.itemId.toString()).isEqualTo(milkId)
        assertThat(intent.qtyMilli).isEqualTo(3000)
    }

    @Test
    fun `only a paid link marks a payment as received`() {
        push(newHome())
        val now = Instant.now()
        val payment = PaymentEntity(
            id = UuidV7.newId(), tenantId = tenantId, debtorId = debtorId, amountPaise = 5000, status = "LINK_OPEN",
            method = "UPI_GATEWAY", gateway = "RAZORPAY", gatewayLinkId = "plink_${UUID.randomUUID()}", createdAt = now, updatedAt = now
        )
        payments.save(payment)
        fun event(name: String, paid: Long? = null) = mapOf(
            "event" to name,
            "payload" to mapOf(
                "payment_link" to mapOf("entity" to mapOf("id" to payment.gatewayLinkId, "amount" to 5000)),
                "payment" to paid?.let { mapOf("entity" to mapOf("id" to "pay_${payment.id}", "amount" to it)) }
            )
        )
        fun status() = payments.findById(payment.id).get().status

        val run = UUID.randomUUID()
        for (name in listOf("payment_link.cancelled", "payment_link.expired", "payment.failed")) {
            assertThat(razorpay("collect", "$run-$name", event(name))).isEqualTo("IGNORED_EVENT")
            assertThat(status()).isEqualTo("LINK_OPEN")
        }
        assertThat(razorpay("collect", "$run-short", event("payment_link.paid", paid = 100))).isEqualTo("AMOUNT_MISMATCH")
        assertThat(status()).isEqualTo("LINK_OPEN")

        assertThat(razorpay("collect", "$run-paid", event("payment_link.paid", paid = 5000))).isEqualTo("POSTED")
        assertThat(status()).isEqualTo("POSTED")
        assertThat(razorpay("collect", "$run-paid", event("payment_link.paid", paid = 5000))).isEqualTo("IGNORED_DUPLICATE")
    }

    @Test
    fun `every monthly renewal moves the paid period forward`() {
        val subId = "sub_${UUID.randomUUID()}"
        subscriptions.save(subscriptions.findByTenantId(tenantId)!!.copy(planId = "khata", razorpaySubId = subId))
        fun charged(currentEnd: Long) = mapOf(
            "event" to "subscription.charged",
            "payload" to mapOf("subscription" to mapOf("entity" to mapOf("id" to subId, "current_end" to currentEnd)))
        )
        val run = UUID.randomUUID()
        for ((month, end) in listOf(1_800_000_000L, 1_802_592_000L).withIndex()) {
            assertThat(razorpay("billing", "$run-$month", charged(end))).isEqualTo("PROCESSED")
            val sub = subscriptions.findByTenantId(tenantId)!!
            assertThat(sub.status).isEqualTo("ACTIVE")
            assertThat(sub.currentPeriodEndsAt).isEqualTo(Instant.ofEpochSecond(end))
        }
        assertThat(razorpay("billing", "$run-1", charged(1L))).isEqualTo("IGNORED_DUPLICATE")
    }
}
