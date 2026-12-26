package io.github.roman1197.learnmath.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.roman1197.learnmath.R

/** Школьная тетрадь: бумага в клетку, синяя ручка, красные поля, маркеры. */
object Ink {
    val paper = Color(0xFFF8FAFD)
    val grid = Color(0xFFDCE7F4)
    val pen = Color(0xFF22307A)
    val soft = Color(0xFF5C6796)
    val margin = Color(0xFFF0A3AC)
    val red = Color(0xFFC62B41)
    val green = Color(0xFF1E7F56)
    val greenSoft = Color(0xFFC9EFD9)
    val redSoft = Color(0xFFFCDDE1)
    val marker = Color(0xFFFFE36B)
    val violet = Color(0xFF5B49D6)
    val violetLight = Color(0xFFA79CEB)
}

private val Hand = FontFamily(
    Font(R.font.balsamiq_regular, FontWeight.Normal),
    Font(R.font.balsamiq_bold, FontWeight.Bold),
)

private fun style(size: Int, line: Int, bold: Boolean = false) =
    TextStyle(fontFamily = Hand, fontSize = size.sp, lineHeight = line.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)

@Composable
fun LearnTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = lightColorScheme(
        primary = Ink.violet, onPrimary = Color.White, background = Ink.paper, onBackground = Ink.pen,
        surface = Color.White, onSurface = Ink.pen, onSurfaceVariant = Ink.soft, error = Ink.red,
        outline = Ink.pen, secondaryContainer = Ink.marker, onSecondaryContainer = Ink.pen,
        surfaceContainerHigh = Color.White,
    ),
    typography = Typography(
        displayLarge = style(60, 66, true),
        headlineLarge = style(32, 38, true),
        headlineMedium = style(24, 30, true),
        titleMedium = style(19, 25, true),
        bodyLarge = style(17, 24),
        bodyMedium = style(15, 21),
        labelLarge = style(18, 24, true),
    ),
) {
    CompositionLocalProvider(LocalContentColor provides Ink.pen, content = content)
}

/** Лист в клетку с красными полями справа. */
fun Modifier.notebook(): Modifier = background(Ink.paper).drawBehind {
    val step = 22.dp.toPx()
    var x = step
    while (x < size.width) {
        drawLine(Ink.grid, Offset(x, 0f), Offset(x, size.height), 1f)
        x += step
    }
    var y = step
    while (y < size.height) {
        drawLine(Ink.grid, Offset(0f, y), Offset(size.width, y), 1f)
        y += step
    }
    val m = size.width - 14.dp.toPx()
    drawLine(Ink.margin, Offset(m, 0f), Offset(m, size.height), 2.dp.toPx())
}

@Composable
fun Page(title: String?, onBack: (() -> Unit)?, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().notebook().safeDrawingPadding().imePadding()
            .verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 28.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (title != null || onBack != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onBack != null) BackButton(onBack)
                if (title != null) Text(title, style = MaterialTheme.typography.headlineMedium)
            }
        }
        content()
    }
}

@Composable
fun BackButton(onClick: () -> Unit) = Box(
    Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick)
        .semantics { contentDescription = "Назад" },
    contentAlignment = Alignment.Center,
) { Text("←", style = MaterialTheme.typography.headlineMedium) }

private val shape = RoundedCornerShape(16.dp)

@Composable
fun BigButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) = Button(
    onClick, modifier.fillMaxWidth().heightIn(min = 56.dp), enabled, shape,
    colors = ButtonDefaults.buttonColors(containerColor = Ink.violet, contentColor = Color.White),
) { Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center) }

@Composable
fun PlainButton(text: String, modifier: Modifier = Modifier, color: Color = Ink.pen, onClick: () -> Unit) = Button(
    onClick, modifier.fillMaxWidth().heightIn(min = 52.dp), shape = shape,
    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = color),
    border = BorderStroke(2.dp, color),
) { Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center) }

/** Карточка, обведённая ручкой. */
@Composable
fun Card(
    modifier: Modifier = Modifier,
    fill: Color = Color.White,
    line: Color = Ink.pen,
    onClick: (() -> Unit)? = null,
    gap: Dp = 6.dp,
    content: @Composable ColumnScope.() -> Unit,
) = Column(
    modifier.fillMaxWidth().clip(shape).background(fill).border(2.dp, line, shape)
        .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
        .padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(gap),
    content = content,
)

@Composable
fun Choice(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) = Box(
    modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
        .background(if (selected) Ink.marker else Color.White)
        .border(2.dp, if (selected) Ink.pen else Ink.grid, RoundedCornerShape(12.dp))
        .clickable(role = Role.Checkbox, onClickLabel = if (selected) "выбрано" else null, onClick = onClick)
        .padding(horizontal = 6.dp, vertical = 10.dp),
    contentAlignment = Alignment.Center,
) { Text(text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center) }

@Composable
fun Soft(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, style = MaterialTheme.typography.bodyMedium, color = Ink.soft)
