package io.github.roman1197.learnmath.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

enum class Mood { SLY, HURT, BEATEN }

private val skins = listOf(
    Color(0xFFFF9E80), Color(0xFF7FD6B0), Color(0xFF8FB8FF), Color(0xFFFFC95C), Color(0xFFC3A6FF),
    Color(0xFFFF94BE), Color(0xFF79D3E8), Color(0xFFB9DB6A), Color(0xFF9182F2),
)

/** У монстра столько глаз, на какое число умножаем: глаза помогают запомнить, чья это таблица. */
@Composable
fun Monster(table: Int, mood: Mood, modifier: Modifier = Modifier, locked: Boolean = false) = Canvas(
    modifier.semantics { contentDescription = "Монстр, глаз: $table" },
) {
    val s = size.minDimension
    val left = (size.width - s) / 2
    val top = (size.height - s) / 2
    fun p(x: Float, y: Float) = Offset(left + x * s, top + y * s)
    val pen = Stroke(s * 0.022f, cap = StrokeCap.Round)
    val ink = if (locked) Ink.soft else Ink.pen
    val skin = if (locked) Ink.grid else skins[(table - 2) % skins.size]
    fun line(a: Offset, b: Offset) = drawLine(ink, a, b, pen.width, StrokeCap.Round)

    // Ноги и рога у разных монстров разные.
    val legs = if (table % 2 == 0) listOf(0.36f, 0.64f) else listOf(0.3f, 0.5f, 0.7f)
    legs.forEach { x ->
        line(p(x, 0.84f), p(x, 0.95f))
        line(p(x, 0.95f), p(x + 0.05f, 0.95f))
    }
    when (table % 3) {
        0 -> listOf(-1, 1).forEach { d -> horn(p(0.5f + d * 0.2f, 0.2f), p(0.5f + d * 0.3f, 0.04f), p(0.5f + d * 0.32f, 0.26f), ink, pen) }
        1 -> {
            line(p(0.5f, 0.16f), p(0.5f, 0.05f))
            drawCircle(ink, s * 0.03f, p(0.5f, 0.05f))
        }
        else -> listOf(0.38f, 0.5f, 0.62f).forEach { x -> line(p(x, 0.18f), p(x + (x - 0.5f) * 0.4f, 0.06f)) }
    }

    val body = Path().apply {
        moveTo(p(0.5f, 0.14f))
        curve(p(0.8f, 0.14f), p(0.9f, 0.34f), p(0.9f, 0.56f))
        curve(p(0.9f, 0.8f), p(0.76f, 0.87f), p(0.5f, 0.87f))
        curve(p(0.24f, 0.87f), p(0.1f, 0.8f), p(0.1f, 0.56f))
        curve(p(0.1f, 0.34f), p(0.2f, 0.14f), p(0.5f, 0.14f))
        close()
    }
    drawPath(body, skin, style = Fill)
    drawPath(body, ink, style = pen)

    val rows = when (table) {
        2, 3 -> listOf(table)
        4 -> listOf(2, 2)
        5 -> listOf(2, 3)
        6 -> listOf(3, 3)
        7 -> listOf(3, 4)
        8 -> listOf(4, 4)
        9 -> listOf(4, 5)
        else -> listOf(3, 4, 3)
    }
    val r = s * when (rows.size) { 1 -> 0.1f; 2 -> 0.07f; else -> 0.06f }
    rows.forEachIndexed { row, n ->
        val y = 0.42f + (row - (rows.size - 1) / 2f) * (2.3f * r / s)
        repeat(n) { i ->
            val c = p(0.5f + (i - (n - 1) / 2f) * (2.25f * r / s), y)
            eye(c, r, mood, ink, i)
        }
    }

    val m = Path()
    when (mood) {
        Mood.SLY -> {
            m.moveTo(p(0.34f, 0.68f))
            m.curve(p(0.42f, 0.79f), p(0.58f, 0.79f), p(0.66f, 0.68f))
            line(p(0.44f, 0.74f), p(0.46f, 0.69f))
            line(p(0.46f, 0.69f), p(0.49f, 0.755f))
        }
        Mood.HURT -> {
            m.moveTo(p(0.36f, 0.74f))
            m.lineTo(p(0.43f, 0.69f))
            m.lineTo(p(0.5f, 0.74f))
            m.lineTo(p(0.57f, 0.69f))
            m.lineTo(p(0.64f, 0.74f))
        }
        Mood.BEATEN -> {
            m.moveTo(p(0.36f, 0.76f))
            m.curve(p(0.44f, 0.66f), p(0.56f, 0.66f), p(0.64f, 0.76f))
        }
    }
    drawPath(m, ink, style = pen)
}

private fun DrawScope.eye(c: Offset, r: Float, mood: Mood, ink: Color, i: Int) {
    drawCircle(Color.White, r, c)
    drawCircle(ink, r, c, style = Stroke(r * 0.2f))
    if (mood == Mood.BEATEN) {
        val d = r * 0.42f
        drawLine(ink, c + Offset(-d, -d), c + Offset(d, d), r * 0.24f, StrokeCap.Round)
        drawLine(ink, c + Offset(d, -d), c + Offset(-d, d), r * 0.24f, StrokeCap.Round)
        return
    }
    val look = if (mood == Mood.HURT) Offset(0f, -r * 0.35f) else Offset(if (i % 2 == 0) r * 0.2f else -r * 0.1f, r * 0.25f)
    drawCircle(ink, r * 0.42f, c + look)
    if (mood == Mood.SLY) {
        // Хитрое веко.
        drawArc(ink, 200f, 140f, false, Rect(c, r * 1.02f).topLeft, Size(r * 2.04f, r * 2.04f), style = Stroke(r * 0.4f))
    }
}

private fun DrawScope.horn(a: Offset, tip: Offset, b: Offset, ink: Color, pen: Stroke) {
    val path = Path().apply {
        moveTo(a)
        lineTo(tip)
        lineTo(b)
        close()
    }
    drawPath(path, Color.White)
    drawPath(path, ink, style = pen)
}

private fun Path.moveTo(o: Offset) = moveTo(o.x, o.y)
private fun Path.lineTo(o: Offset) = lineTo(o.x, o.y)
private fun Path.curve(a: Offset, b: Offset, c: Offset) = cubicTo(a.x, a.y, b.x, b.y, c.x, c.y)
