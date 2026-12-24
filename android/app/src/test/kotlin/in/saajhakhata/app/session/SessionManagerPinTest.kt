package `in`.saajhakhata.app.session

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import `in`.saajhakhata.app.security.PinCheck
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SessionManagerPinTest {
    @get:Rule val folder = TemporaryFolder()

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val store by lazy {
        PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "session.preferences_pb") }
    }
    private val sessions by lazy { SessionManager(store, scope) }

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun `the PIN opens the app and is not stored as typed`() = runBlocking {
        assertFalse(sessions.sessionFlow.first().hasPin)
        sessions.setPin("4711")

        assertTrue(sessions.sessionFlow.first().hasPin)
        assertFalse(store.data.first().asMap().values.any { it.toString().contains("4711") })
        assertEquals(PinCheck.Wrong, sessions.checkPin("4712"))
        assertEquals(PinCheck.Ok, sessions.checkPin("4711"))
    }

    @Test
    fun `every fifth wrong try means a longer wait, even for the right PIN`() = runBlocking {
        sessions.setPin("4711")
        repeat(4) { assertEquals(PinCheck.Wrong, sessions.checkPin("0000", now = 0)) }
        assertEquals(PinCheck.Wait(30), sessions.checkPin("0000", now = 0))
        assertEquals(PinCheck.Wait(1), sessions.checkPin("4711", now = 29_500))

        repeat(4) { assertEquals(PinCheck.Wrong, sessions.checkPin("0000", now = 30_000)) }
        assertEquals(PinCheck.Wait(60), sessions.checkPin("0000", now = 30_000))
        assertEquals(PinCheck.Ok, sessions.checkPin("4711", now = 90_000))
        assertEquals(PinCheck.Wrong, sessions.checkPin("0000", now = 90_000))
    }

    @Test
    fun `logging out removes the PIN`() = runBlocking {
        sessions.setPin("4711")
        sessions.clearSession()
        assertFalse(sessions.sessionFlow.first().hasPin)
    }
}
