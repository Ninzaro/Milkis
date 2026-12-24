package `in`.saajhakhata.app

import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import `in`.saajhakhata.app.session.SessionManager
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith

/** Opens the app the way people do, with the demo data, and keeps a picture of each screen. */
@RunWith(AndroidJUnit4::class)
class ScreensTest {

    @get:Rule(order = -2) val app = createAndroidComposeRule<MainActivity>()

    private fun text(@StringRes id: Int, vararg args: Any) = app.activity.getString(id, *args)

    private fun waitFor(text: String) = app.waitUntil(20_000) {
        app.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }

    private fun picture(name: String) {
        app.waitForIdle()
        Thread.sleep(500) // ripples and sliding dialogs are not part of what Compose waits for
        val file = File(app.activity.getExternalFilesDir("screens"), "$name.png")
        val screen = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        file.outputStream().use { screen.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** What was on screen when a step did not work. */
    @get:Rule(order = -1)
    val onFailure = object : TestWatcher() {
        override fun failed(e: Throwable, description: Description) = picture("failed-${description.methodName}")
    }

    @Before
    fun logOut() {
        runBlocking { SessionManager.getInstance(app.activity).clearSession() }
        waitFor(text(R.string.login_vendor_title))
    }

    @Test
    fun vendorScreens() {
        picture("1-login")
        app.onNodeWithText("Demo: vendor").performScrollTo().performClick()
        waitFor(text(R.string.tab_delivery))
        picture("2-vendor-home")

        app.onNodeWithText(text(R.string.tab_delivery)).performClick()
        waitFor(text(R.string.plan_holiday))
        picture("3-vendor-round")
        app.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("2.5 L", substring = true))

        app.onNodeWithText(text(R.string.tab_order)).performClick()
        waitFor("अमित")
        app.onNode(hasText("अमित", substring = true)).performScrollTo().performClick()
        waitFor("2.5") // what Amit asked for is filled in
        picture("4-vendor-order")

        app.onNodeWithText(text(R.string.tab_khata)).performClick()
        waitFor("राजेश")
        picture("5-vendor-customers")
        app.onAllNodesWithText("राजेश", substring = true).onFirst().performClick()
        waitFor(text(R.string.dialog_delete_customer_title))
        picture("6-vendor-customer")
    }

    @Test
    fun homeScreens() {
        app.onNodeWithText("Demo: customer").performScrollTo().performClick()
        waitFor(text(R.string.plan_upcoming_title))
        picture("7-home")

        app.onNodeWithText(text(R.string.btn_skip_calendar)).performClick()
        waitFor(text(R.string.skip_from_date))
        picture("8-home-holiday")
        app.onNodeWithText(text(R.string.btn_save_skip)).performClick()
        waitFor(text(R.string.plan_holiday))

        app.onAllNodesWithText(text(R.string.intent_dialog_title)).onFirst().performClick()
        waitFor(text(R.string.intent_qty))
        picture("9-home-order")
    }
}
