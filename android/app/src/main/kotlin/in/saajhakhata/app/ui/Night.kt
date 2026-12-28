package `in`.saajhakhata.app.ui

import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import `in`.saajhakhata.app.util.IstDate

/** The round starts before dawn, so the page is dark from five in the evening to seven in the morning. */
fun isNightHour(hour: Int): Boolean = hour >= 17 || hour < 7

/** Night by the clock, or whenever the phone itself is set to dark. */
@Composable
fun rememberNight(): Boolean = rememberByClock { isNightHour(IstDate.hour()) } || isSystemInDarkTheme()

/** The red cover runs under the status bar, so its icons are always light. */
@Composable
fun SystemBars(activity: ComponentActivity, night: Boolean) {
    LaunchedEffect(night) {
        activity.enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = if (night) {
                SystemBarStyle.dark(Color.TRANSPARENT)
            } else {
                SystemBarStyle.light(Color.TRANSPARENT, Color.DKGRAY)
            }
        )
    }
}
