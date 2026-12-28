package `in`.saajhakhata.app.ui

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import `in`.saajhakhata.app.R
import java.util.Locale

/** Hindi unless English is chosen. Not the phone's language: many phones here are in English while their owners read Hindi. */
object AppLanguage {
    private const val HINDI = "hi"
    private const val ENGLISH = "en"

    private fun settings(context: Context) = context.getSharedPreferences("app_language", Context.MODE_PRIVATE)

    fun wrap(base: Context): Context {
        val locale = Locale(settings(base).getString("language", HINDI)!!, "IN")
        Locale.setDefault(locale)
        return base.createConfigurationContext(Configuration(base.resources.configuration).apply { setLocale(locale) })
    }

    fun switch(activity: Activity) {
        val other = if (settings(activity).getString("language", HINDI) == HINDI) ENGLISH else HINDI
        settings(activity).edit().putString("language", other).apply()
        activity.recreate()
    }
}

/** Shows the other language's name in that language, so whoever needs it can read it. */
@Composable
fun LanguageButton() {
    val activity = LocalContext.current as? Activity ?: return
    TextButton(
        onClick = { AppLanguage.switch(activity) },
        colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current) // also stands on the red cover
    ) {
        Text(stringResource(R.string.other_language), style = MaterialTheme.typography.titleMedium)
    }
}
