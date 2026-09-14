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
import org.springframework.test.context.bean.override.mockito.MockitoBean

@SpringBootTest
@AutoConfigureMockMvc
abstract class BaseApiTest {

    @MockitoBean
    protected lateinit var debtorRepository: DebtorRepository

    @MockitoBean
    protected lateinit var membershipRepository: MembershipRepository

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
}
