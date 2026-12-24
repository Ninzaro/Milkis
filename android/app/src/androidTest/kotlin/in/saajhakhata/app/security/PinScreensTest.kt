package `in`.saajhakhata.app.security

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import `in`.saajhakhata.app.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PinScreensTest {

    @get:Rule val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun type(pin: String) = pin.forEach { compose.onNodeWithText(it.toString()).performClick() }

    @Test
    fun aNewPinIsAskedTwice() {
        var chosen: String? = null
        compose.setContent { PinSetupScreen(onChosen = { chosen = it }) }

        type("4711")
        type("4712")
        compose.onNodeWithText(context.getString(R.string.pin_mismatch)).assertIsDisplayed()
        assertNull(chosen)
        type("4711")
        type("4711")
        assertEquals("4711", chosen)
    }

    @Test
    fun thisPhoneCanHashAPinAndKeepALogin() {
        assertTrue(Pin.matches("4711", Pin.hash("4711")))

        val cipher = KeystoreTokenCipher()
        val stored = cipher.encrypt("a login")
        assertEquals("a login", KeystoreTokenCipher().decrypt(stored))
        assertNull(cipher.decrypt("a login stored by an older version"))
    }
}
