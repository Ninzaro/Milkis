package `in`.saajhakhata.app.vendor

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import `in`.saajhakhata.app.R
import `in`.saajhakhata.app.contacts.ui.ContactsImportScreen
import `in`.saajhakhata.app.session.SessionData
import `in`.saajhakhata.app.vendor.ui.CollectScreen
import `in`.saajhakhata.app.vendor.ui.CustomerBookScreen
import `in`.saajhakhata.app.vendor.ui.KhataScreen
import `in`.saajhakhata.app.vendor.ui.RoundScreen
import `in`.saajhakhata.app.vendor.ui.SalesScreen
import `in`.saajhakhata.app.vendor.ui.ShopScreen
import `in`.saajhakhata.app.vendor.ui.VendorProductsScreen
import `in`.saajhakhata.app.vendor.ui.VendorSettingsScreen
import `in`.saajhakhata.core.design.theme.Book

enum class VendorTab(@StringRes val title: Int, @DrawableRes val icon: Int) {
    ROUND(R.string.tab_round, R.drawable.ic_tab_round),
    BOOK(R.string.tab_book, R.drawable.ic_tab_book),
    COLLECT(R.string.tab_collect, R.drawable.ic_tab_collect),
    SHOP(R.string.tab_shop, R.drawable.ic_tab_shop)
}

/** Pages that open over a tab. A customer's page is their id. */
enum class VendorPage { PRODUCTS, SALES, CONTACTS, SETTINGS }

/** The milkman's four tabs, in the order of his day: deliver, look up, collect, run the shop. */
@Composable
fun VendorShell(
    sessionData: SessionData,
    onOpenRoleSwitcher: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier
) {
    var tab by rememberSaveable { mutableStateOf(VendorTab.ROUND) }
    var page by rememberSaveable { mutableStateOf<VendorPage?>(null) }
    var customerId by rememberSaveable { mutableStateOf<String?>(null) }
    val tabStates = rememberSaveableStateHolder()

    BackHandler(enabled = tab != VendorTab.ROUND) { tab = VendorTab.ROUND }
    BackHandler(enabled = page != null) { page = null }
    BackHandler(enabled = customerId != null) { customerId = null }

    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        val openCustomer = customerId
        when {
            openCustomer != null -> Page {
                CustomerBookScreen(sessionData, openCustomer, onBack = { customerId = null })
            }
            page == VendorPage.PRODUCTS -> Page { VendorProductsScreen(sessionData, onBack = { page = null }) }
            page == VendorPage.SALES -> Page { SalesScreen(sessionData, onBack = { page = null }) }
            page == VendorPage.CONTACTS -> ContactsImportScreen(
                onDismiss = { page = null },
                onImportFinished = { page = null }
            )
            page == VendorPage.SETTINGS -> Page {
                VendorSettingsScreen(sessionData, onBack = { page = null }, onLogout = onLogout)
            }
            else -> Column {
                Box(modifier = Modifier.weight(1f)) {
                    tabStates.SaveableStateProvider(tab) {
                        when (tab) {
                            VendorTab.ROUND -> RoundScreen(
                                sessionData = sessionData,
                                onOpenBook = { tab = VendorTab.BOOK },
                                onOpenProducts = { page = VendorPage.PRODUCTS }
                            )
                            VendorTab.BOOK -> KhataScreen(
                                sessionData = sessionData,
                                onOpenCustomer = { customerId = it },
                                onOpenContacts = { page = VendorPage.CONTACTS }
                            )
                            VendorTab.COLLECT -> CollectScreen(sessionData)
                            VendorTab.SHOP -> ShopScreen(
                                sessionData = sessionData,
                                onOpen = { page = it },
                                onOpenRoleSwitcher = onOpenRoleSwitcher,
                                onLogout = onLogout
                            )
                        }
                    }
                }
                BookTabs(current = tab, onSelect = { tab = it })
            }
        }
    }
}

/** A full page without tabs keeps clear of the phone's own buttons. */
@Composable
private fun Page(content: @Composable () -> Unit) {
    Box(modifier = Modifier.fillMaxSize().navigationBarsPadding()) { content() }
}

@Composable
private fun BookTabs(current: VendorTab, onSelect: (VendorTab) -> Unit) {
    val book = Book.colors
    Surface(color = book.tabs) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind { drawRect(book.rule, size = Size(size.width, 1.dp.toPx())) }
                .navigationBarsPadding()
                .selectableGroup()
        ) {
            VendorTab.entries.forEach { tab ->
                val isCurrent = tab == current
                val ink = if (isCurrent) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .selectable(selected = isCurrent, role = Role.Tab, onClick = { onSelect(tab) })
                        .drawBehind {
                            drawRect(if (isCurrent) book.currentTab else Color.Transparent, size = Size(size.width, 4.dp.toPx()))
                        }
                        .heightIn(min = 68.dp)
                        .padding(top = 8.dp, bottom = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(painterResource(tab.icon), contentDescription = null, tint = ink)
                    Text(
                        text = stringResource(tab.title),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                        color = ink,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
