package `in`.saajhakhata.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import `in`.saajhakhata.app.R
import `in`.saajhakhata.app.util.formatQuantity
import `in`.saajhakhata.core.design.theme.Book

// The shared pieces of the ledger look. Paper is square and ruled; only what you press is round.

/** Where names start, right of the red margin lines. */
val MARGIN = 56.dp

/** The red cover along the top of a page. */
@Composable
fun BookCover(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    end: @Composable RowScope.() -> Unit = {}
) {
    val book = Book.colors
    Surface(color = book.cover, contentColor = book.onCover, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .statusBarsPadding()
                .heightIn(min = 72.dp)
                .padding(start = if (onBack == null) 20.dp else 4.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.btn_back))
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() }
                )
                if (subtitle != null) {
                    Text(text = subtitle, style = MaterialTheme.typography.bodyMedium, color = book.onCoverMuted)
                }
            }
            end()
        }
    }
}

/** A thin rule under a row. */
@Composable
fun Modifier.ruledBelow(color: Color = Book.colors.rule, width: Dp = 1.dp): Modifier = drawBehind {
    val y = size.height - width.toPx() / 2
    drawLine(color, Offset(0f, y), Offset(size.width, y), width.toPx())
}

/** The two red lines that keep the numbers apart from the names. */
@Composable
fun Modifier.marginLines(): Modifier {
    val color = Book.colors.marginLine
    return drawBehind {
        for (x in listOf(MARGIN.toPx(), (MARGIN + 3.dp).toPx())) {
            drawLine(color, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
        }
    }
}

/** One line of the book: a number in the margin, a name, and something at the end. */
@Composable
fun BookRow(
    number: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    end: @Composable RowScope.() -> Unit = {},
    content: @Composable () -> Unit
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .ruledBelow()
            .marginLines()
            .heightIn(min = 60.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = number,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.width(MARGIN)
        )
        Box(modifier = Modifier.weight(1f).padding(start = 18.dp, top = 6.dp, bottom = 6.dp)) { content() }
        Row(
            modifier = Modifier.padding(start = 8.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = end
        )
    }
}

/** The one main action of a page. */
@Composable
fun MainButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    minHeight: Dp = 60.dp,
    style: TextStyle = MaterialTheme.typography.titleLarge
) {
    Button(onClick = onClick, enabled = enabled, modifier = modifier.fillMaxWidth().heightIn(min = minHeight)) {
        Text(text = text, style = style, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    }
}

/** A second choice, drawn in ink. */
@Composable
fun SecondButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val ink = MaterialTheme.colorScheme.onBackground
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        border = BorderStroke(2.dp, if (enabled) ink else MaterialTheme.colorScheme.outlineVariant),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = ink),
        modifier = modifier.heightIn(min = 52.dp)
    ) {
        Text(text = text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    }
}

/** Quiet things and undo: underlined words, still 48 dp high. */
@Composable
fun QuietButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onBackground
) {
    TextButton(
        onClick = onClick,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp),
        modifier = modifier.heightIn(min = 48.dp)
    ) {
        Text(text = text, style = MaterialTheme.typography.bodyLarge, color = color, textDecoration = TextDecoration.Underline)
    }
}

/** A big number, then the unit and the product at reading size. The number font has no Hindi letters. */
@Composable
fun quantityText(qtyMilli: Long, unitCode: String, itemName: String): AnnotatedString {
    val small = MaterialTheme.typography.titleLarge
    return buildAnnotatedString {
        append(formatQuantity(qtyMilli, ""))
        withStyle(SpanStyle(fontSize = small.fontSize)) { append(" $unitCode") }
        if (itemName.isNotEmpty()) withStyle(small.toSpanStyle()) { append(" $itemName") }
    }
}

/** Less, the quantity, more. Big enough for a cold thumb. */
@Composable
fun QuantityStepper(
    qtyMilli: Long,
    stepMilli: Long,
    unitCode: String,
    itemName: String,
    onChange: (Long) -> Unit,
    modifier: Modifier = Modifier,
    numberStyle: TextStyle = MaterialTheme.typography.displayLarge
) {
    val step = stepMilli.coerceAtLeast(1)
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        StepKey("−", stringResource(R.string.qty_less, itemName), enabled = qtyMilli > step) { onChange(qtyMilli - step) }
        Text(
            text = quantityText(qtyMilli, unitCode, itemName),
            style = numberStyle,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f)
        )
        StepKey("+", stringResource(R.string.qty_more, itemName)) { onChange(qtyMilli + step) }
    }
}

@Composable
private fun StepKey(sign: String, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val color = if (enabled) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.outlineVariant
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(60.dp)
            .clip(CircleShape)
            .border(2.dp, if (enabled) MaterialTheme.colorScheme.outline else color, CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label }
    ) {
        Text(text = sign, style = MaterialTheme.typography.headlineLarge, color = color)
    }
}

/** A name on the left, money on the right. */
@Composable
fun SumLine(label: String, amount: String, modifier: Modifier = Modifier, strong: Boolean = false) {
    val style = if (strong) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, style = style, modifier = Modifier.weight(1f))
        Text(text = amount, style = if (strong) MaterialTheme.typography.displaySmall else style)
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleLarge,
        modifier = modifier.semantics { heading() }
    )
}
