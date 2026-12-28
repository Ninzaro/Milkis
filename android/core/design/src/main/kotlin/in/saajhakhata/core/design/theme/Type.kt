package `in`.saajhakhata.core.design.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp
import `in`.saajhakhata.core.design.R

/** One family for Hindi and English. Open licence, see assets/licenses. */
private val Anek = FontFamily(
    Font(R.font.anek_regular, FontWeight.Normal),
    Font(R.font.anek_semibold, FontWeight.SemiBold),
    Font(R.font.anek_bold, FontWeight.Bold)
)

/** Narrow and heavy, so a quantity reads at arm's length. Has numbers, money and units, no Hindi. */
private val AnekNarrow = FontFamily(Font(R.font.anek_narrow_bold, FontWeight.Bold))

private fun style(size: Int, line: Int, weight: FontWeight = FontWeight.Normal, family: FontFamily = Anek) = TextStyle(
    fontFamily = family,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    fontFeatureSettings = "tnum" // digits of one width, so columns of money line up
)

// Reading text is 16 sp or more. Only labelSmall is 14.
internal val BookTypography = Typography(
    displayLarge = style(52, 56, FontWeight.Bold, AnekNarrow),
    displayMedium = style(40, 44, FontWeight.Bold, AnekNarrow),
    displaySmall = style(34, 40, FontWeight.Bold, AnekNarrow),
    headlineLarge = style(30, 38, FontWeight.Bold),
    headlineMedium = style(26, 34, FontWeight.Bold),
    headlineSmall = style(24, 30, FontWeight.SemiBold),
    titleLarge = style(22, 30, FontWeight.SemiBold),
    titleMedium = style(18, 26, FontWeight.SemiBold),
    titleSmall = style(17, 24, FontWeight.SemiBold),
    bodyLarge = style(18, 26),
    bodyMedium = style(16, 23),
    bodySmall = style(16, 22),
    labelLarge = style(18, 24, FontWeight.SemiBold),
    labelMedium = style(16, 22, FontWeight.SemiBold),
    labelSmall = style(14, 19)
)

/** A quantity or amount in a table cell. */
val CellNumber = style(24, 30, FontWeight.Bold, AnekNarrow)
