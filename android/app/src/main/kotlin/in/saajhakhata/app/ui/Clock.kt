package `in`.saajhakhata.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import `in`.saajhakhata.app.util.IstDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow

/**
 * Something that depends on the time, read again every minute and as soon as the app comes back on screen.
 * A phone left open overnight must not write the morning's milk on yesterday's page.
 */
@Composable
fun <T> rememberByClock(read: () -> T): T {
    val owner = LocalLifecycleOwner.current
    val value by produceState(read()) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = read()
                delay(60_000)
            }
        }
    }
    return value
}

@Composable
fun rememberToday(): String = rememberByClock { IstDate.today() }

/** Watches the database. Asks again only when one of the [keys] changes, not each time the screen is drawn. */
@Composable
fun <T> watch(vararg keys: Any?, initial: T, query: () -> Flow<T>): State<T> =
    remember(*keys) { query() }.collectAsState(initial)
