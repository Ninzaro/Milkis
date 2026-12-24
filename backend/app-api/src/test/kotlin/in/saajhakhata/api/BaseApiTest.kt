package `in`.saajhakhata.api

import `in`.saajhakhata.persist.repository.AppUserRepository
import `in`.saajhakhata.persist.repository.AuditEventRepository
import `in`.saajhakhata.persist.repository.DebtorItemRepository
import `in`.saajhakhata.persist.repository.DebtorRepository
import `in`.saajhakhata.persist.repository.ItemRepository
import `in`.saajhakhata.persist.repository.LedgerEntryRepository
import `in`.saajhakhata.persist.repository.MembershipRepository
import `in`.saajhakhata.persist.repository.PlanRepository
import `in`.saajhakhata.persist.repository.SubscriptionRepository
import `in`.saajhakhata.persist.repository.TenantRepository
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcOperations
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcOperations
import org.mockito.Mockito
import org.springframework.test.context.bean.override.mockito.MockitoBean

@SpringBootTest(
    properties = [
        "spring.autoconfigure.exclude=" +
            "org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration," +
            "org.springframework.boot.autoconfigure.data.jdbc.JdbcRepositoriesAutoConfiguration," +
            "org.springframework.boot.autoconfigure.flyway.FlywayAutoConfiguration",
        "saajhakhata.jwt.secret=test-only-jwt-secret-at-least-32-bytes-long",
        "saajhakhata.auth.otp-provider=mock",
        "saajha.razorpay.webhook-secret=test_razorpay_webhook_secret",
        "saajha.whatsapp.app-secret=test_whatsapp_app_secret",
        "saajha.whatsapp.verify-token=test_whatsapp_verify_token"
    ]
)
@AutoConfigureMockMvc
@Import(BaseApiTest.TestJdbcConfig::class)
abstract class BaseApiTest {

    @TestConfiguration
    class TestJdbcConfig {
        @Bean
        fun namedParameterJdbcOperations(): NamedParameterJdbcOperations {
            val jdbcOps = Mockito.mock(JdbcOperations::class.java)
            val namedOps = Mockito.mock(NamedParameterJdbcOperations::class.java)
            Mockito.`when`(namedOps.jdbcOperations).thenReturn(jdbcOps)
            return namedOps
        }
    }

    @MockitoBean
    protected lateinit var debtorRepository: DebtorRepository

    @MockitoBean
    protected lateinit var membershipRepository: MembershipRepository

    @MockitoBean
    protected lateinit var loginLinkRepository: `in`.saajhakhata.persist.repository.LoginLinkRepository

    @MockitoBean
    protected lateinit var subscriptionRepository: SubscriptionRepository

    @MockitoBean
    protected lateinit var planRepository: PlanRepository

    @MockitoBean
    protected lateinit var tenantRepository: TenantRepository

    @MockitoBean
    protected lateinit var appUserRepository: AppUserRepository

    @MockitoBean
    protected lateinit var auditEventRepository: AuditEventRepository

    @MockitoBean
    protected lateinit var ledgerEntryRepository: LedgerEntryRepository

    @MockitoBean
    protected lateinit var itemRepository: ItemRepository

    @MockitoBean
    protected lateinit var debtorItemRepository: DebtorItemRepository

    @MockitoBean
    protected lateinit var mutationAckRepository: `in`.saajhakhata.persist.repository.MutationAckRepository

    @MockitoBean
    protected lateinit var syncEventRepository: `in`.saajhakhata.persist.repository.SyncEventRepository

    @MockitoBean
    protected lateinit var paymentRepository: `in`.saajhakhata.persist.repository.PaymentRepository

    @MockitoBean
    protected lateinit var intentRepository: `in`.saajhakhata.persist.repository.IntentRepository

    @MockitoBean
    protected lateinit var skipWindowRepository: `in`.saajhakhata.persist.repository.SkipWindowRepository

    @MockitoBean
    protected lateinit var userDeviceTokenRepository: `in`.saajhakhata.persist.repository.UserDeviceTokenRepository

    @MockitoBean
    protected lateinit var gatewayEventRepository: `in`.saajhakhata.persist.repository.GatewayEventRepository
}
