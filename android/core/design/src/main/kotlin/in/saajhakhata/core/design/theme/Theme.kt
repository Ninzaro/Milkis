package `in`.saajhakhata.core.design.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** What a ledger needs and Material has no name for. */
@Immutable
data class BookColors(
    val cover: Color,
    val onCover: Color,
    val onCoverMuted: Color,
    /** The two red lines beside the house numbers. */
    val marginLine: Color,
    val rule: Color,
    /** Written, and the home has not answered yet. */
    val written: Color,
    /** Both sides agreed, or paid. */
    val agreed: Color,
    /** Only for a day that is questioned. */
    val question: Color,
    val onQuestion: Color,
    val holiday: Color,
    /** The door the milkman stands at. */
    val currentDoor: Color,
    val tabs: Color,
    val currentTab: Color
)

private val DayBook = BookColors(
    cover = BahiRed,
    onCover = Color.White,
    onCoverMuted = Color(0xFFFBE4E8),
    marginLine = Color(0xFFD88A98),
    rule = RuleBlue,
    written = PenBlue,
    agreed = PakkaGreen,
    question = Haldi,
    onQuestion = Ink,
    holiday = Shade,
    currentDoor = Paper,
    tabs = Paper,
    currentTab = BahiRed
)

private val NightBook = BookColors(
    cover = NightCover,
    onCover = NightMilk,
    onCoverMuted = Color(0xFFF3D3D8),
    marginLine = Color(0xFFA8344A),
    rule = NightRule,
    written = NightPen,
    agreed = NightGreen,
    question = NightHaldi,
    onQuestion = Ink,
    holiday = Color(0xFF2A3361),
    currentDoor = NightRaised,
    tabs = Color(0xFF0F142A),
    currentTab = NightMilk
)

private val DayScheme = lightColorScheme(
    primary = PenBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE1E6F6),
    onPrimaryContainer = Ink,
    secondary = PakkaGreen,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDDE3F6),
    onSecondaryContainer = Ink,
    tertiary = BahiRed,
    onTertiary = Color.White,
    background = Milk,
    onBackground = Ink,
    surface = Milk,
    onSurface = Ink,
    surfaceVariant = Shade,
    onSurfaceVariant = InkMuted,
    surfaceTint = Color.Transparent,
    surfaceContainerLowest = Paper,
    surfaceContainerLow = Paper,
    surfaceContainer = Paper,
    surfaceContainerHigh = Paper,
    surfaceContainerHighest = Paper,
    outline = Color(0xFF6F7A9C),
    outlineVariant = RuleBlue,
    error = Color(0xFFB42318),
    onError = Color.White,
    errorContainer = Color(0xFFFBE3E0),
    onErrorContainer = Color(0xFF5F1410)
)

private val NightScheme = darkColorScheme(
    primary = NightMilk,
    onPrimary = Ink,
    primaryContainer = NightRaised,
    onPrimaryContainer = NightMilk,
    secondary = NightGreen,
    onSecondary = Ink,
    secondaryContainer = NightRule,
    onSecondaryContainer = NightMilk,
    tertiary = Color(0xFFF0A3B1),
    onTertiary = Ink,
    background = NightPage,
    onBackground = NightMilk,
    surface = NightPage,
    onSurface = NightMilk,
    surfaceVariant = Color(0xFF2A3361),
    onSurfaceVariant = NightMuted,
    surfaceTint = Color.Transparent,
    surfaceContainerLowest = NightPage,
    surfaceContainerLow = NightRaised,
    surfaceContainer = NightRaised,
    surfaceContainerHigh = NightRaised,
    surfaceContainerHighest = NightRaised,
    outline = Color(0xFF7F8CC0),
    outlineVariant = NightRule,
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF5F1410),
    errorContainer = Color(0xFF5B1A20),
    onErrorContainer = Color(0xFFFFDAD6)
)

/** Milk-white on the red cover, by day and by night. */
private fun coverScheme(book: BookColors): ColorScheme = darkColorScheme(
    primary = NightMilk,
    onPrimary = Ink,
    primaryContainer = Color(0x33FFFFFF),
    onPrimaryContainer = book.onCover,
    secondaryContainer = Color(0x26FFFFFF),
    onSecondaryContainer = book.onCover,
    background = book.cover,
    onBackground = book.onCover,
    surface = book.cover,
    onSurface = book.onCover,
    onSurfaceVariant = book.onCoverMuted,
    surfaceTint = Color.Transparent,
    outline = book.onCoverMuted,
    outlineVariant = Color(0x66FFFFFF),
    error = NightHaldi,
    onError = Ink
)

// Paper is square. Only what you press is round: buttons already are, chips and fields use the small sizes.
private val BookShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = CircleShape,
    medium = RoundedCornerShape(0.dp),
    large = RoundedCornerShape(0.dp),
    extraLarge = RoundedCornerShape(0.dp)
)

private val LocalBookColors = staticCompositionLocalOf { DayBook }

object Book {
    val colors: BookColors
        @Composable @ReadOnlyComposable get() = LocalBookColors.current
}

@Composable
fun SaajhaKhataTheme(night: Boolean, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalBookColors provides if (night) NightBook else DayBook) {
        MaterialTheme(
            colorScheme = if (night) NightScheme else DayScheme,
            typography = BookTypography,
            shapes = BookShapes,
            content = content
        )
    }
}

/** The closed book: login, PIN and lock screens are the red cover itself. */
@Composable
fun CoverTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = coverScheme(Book.colors),
        typography = MaterialTheme.typography,
        shapes = MaterialTheme.shapes,
        content = content
    )
}
