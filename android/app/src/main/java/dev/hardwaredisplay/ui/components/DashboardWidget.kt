package dev.hardwaredisplay.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.hardwaredisplay.data.WidgetKind
import dev.hardwaredisplay.data.HistoryPointEntity
import dev.hardwaredisplay.ui.MetricTone
import dev.hardwaredisplay.ui.theme.LocalHdStyle
import dev.hardwaredisplay.ui.theme.NumberFont
import kotlin.math.abs
import kotlin.math.min

private const val GAP_MS = 6_000L

/**
 * Универсальная карточка панели. Один набор элементов — подпись, значение, единица,
 * график — перестраивается под выбранный пользователем вид и размер.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DashboardCard(
    title: String,
    subtitle: String?,
    value: String?,
    unit: String?,
    note: String?,
    tone: MetricTone,
    kind: WidgetKind,
    accent: Color,
    points: List<HistoryPointEntity>?,
    tall: Boolean,
    fontScale: Float,
    modifier: Modifier = Modifier,
    onTap: (() -> Unit)? = null,
    onLongPress: (() -> Unit)? = null,
) {
    val style = LocalHdStyle.current
    // На светлой теме акцентный цвет для текста затемняется, иначе лайм на белом не читается.
    val accentText = if (style.background.luminance() > 0.5f) lerp(accent, Color.Black, 0.45f) else accent
    val valueColor = when (tone) {
        MetricTone.FRESH -> accentText
        MetricTone.WAITING -> style.textSecondary
        MetricTone.STALE, MetricTone.MISSING -> accentText.copy(alpha = 0.9f)
        MetricTone.OFFLINE -> style.textSecondary.copy(alpha = 0.7f)
    }

    val shape = RoundedCornerShape(20.dp)
    val base = Modifier
        .clip(shape)
        .background(style.surface)
        .border(1.dp, style.outline, shape)
        .combinedClickable(
            onClick = { onTap?.invoke() },
            onLongClick = { onLongPress?.invoke() },
        )

    Column(
        modifier = modifier
            .heightIn(min = if (tall) 176.dp else 96.dp)
            .then(base)
            .padding(horizontal = 14.dp, vertical = if (tall) 14.dp else 11.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium.copy(fontSize = (12 * fontScale).sp),
            color = style.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        when (kind) {
            WidgetKind.GAUGE -> GaugeBody(
                value = value,
                unit = unit,
                arcColor = accent,
                textColor = valueColor,
                tall = tall,
                fontScale = fontScale,
            )

            WidgetKind.BAR -> {
                Spacer(Modifier.height(6.dp))
                ValueLine(value, unit, valueColor, fontScale, big = tall)
                Spacer(Modifier.height(10.dp))
                FractionBar(value = value, unit = unit, accent = accent)
            }

            WidgetKind.CHART -> {
                Spacer(Modifier.height(4.dp))
                if (points != null && points.size > 1) {
                    AreaChart(
                        points = points,
                        accent = accent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(if (tall) 92.dp else 46.dp),
                    )
                } else {
                    Spacer(Modifier.height(if (tall) 28.dp else 12.dp))
                }
                ValueLine(value, unit, valueColor, fontScale, big = tall)
            }

            WidgetKind.SPARK -> {
                Spacer(Modifier.height(4.dp))
                ValueLine(value, unit, valueColor, fontScale, big = false)
                Spacer(Modifier.height(6.dp))
                Sparkline(
                    points = points.orEmpty(),
                    accent = accent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (tall) 78.dp else 30.dp),
                )
            }

            WidgetKind.NUMBER -> {
                Spacer(Modifier.height(if (tall) 8.dp else 4.dp))
                ValueLine(value, unit, valueColor, fontScale, big = tall)
            }
        }

        if (subtitle != null || note != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = note ?: subtitle.orEmpty(),
                style = MaterialTheme.typography.labelMedium.copy(fontSize = (11 * fontScale).sp),
                color = if (note != null) valueColor else style.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ValueLine(
    value: String?,
    unit: String?,
    color: Color,
    fontScale: Float,
    big: Boolean,
) {
    val style = LocalHdStyle.current
    Row(verticalAlignment = Alignment.Bottom) {
        Text(
            text = value ?: "—",
            fontFamily = NumberFont,
            fontWeight = FontWeight.Medium,
            fontSize = ((if (big) 40 else 27) * fontScale).sp,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (unit != null) {
            Spacer(Modifier.size(5.dp))
            Text(
                text = unit,
                style = MaterialTheme.typography.labelLarge.copy(fontSize = (12 * fontScale).sp),
                color = style.textSecondary,
                modifier = Modifier.padding(bottom = if (big) 8.dp else 4.dp),
            )
        }
    }
}

@Composable
private fun GaugeBody(
    value: String?,
    unit: String?,
    arcColor: Color,
    textColor: Color,
    tall: Boolean,
    fontScale: Float,
) {
    val style = LocalHdStyle.current
    val fraction = (value?.replace(',', '.')?.toDoubleOrNull() ?: 0.0).let { raw ->
        when {
            unit == "%" -> (raw / 100.0)
            unit == "°C" -> (raw / 100.0)
            unit == "ГГц" -> (raw / 5.0)
            else -> 0.0
        }
    }.coerceIn(0.0, 1.0)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(if (tall) 116.dp else 62.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = if (tall) 9.dp.toPx() else 5.dp.toPx()
            val radius = min(size.width / 2f, size.height) - stroke
            if (radius <= 0f) return@Canvas
            val centerY = size.height - stroke / 2f
            val topLeft = Offset(size.width / 2f - radius, centerY - radius)
            val arcSize = Size(radius * 2f, radius * 2f)
            drawArc(
                color = style.outline,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            drawArc(
                color = arcColor,
                startAngle = 180f,
                sweepAngle = 180f * fraction.toFloat(),
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
        }
        Column(
            modifier = Modifier.padding(top = if (tall) 34.dp else 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = value ?: "—",
                    fontFamily = NumberFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = (if (tall) 30 * fontScale else 19 * fontScale).sp,
                    color = textColor,
                )
                if (unit != null) {
                    Text(
                        text = unit,
                        style = MaterialTheme.typography.labelMedium,
                        color = style.textSecondary,
                        modifier = Modifier.padding(start = 3.dp, bottom = 3.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun FractionBar(value: String?, unit: String?, accent: Color) {
    val style = LocalHdStyle.current
    val fraction = when (unit) {
        "%" -> ((value?.replace(',', '.')?.toDoubleOrNull() ?: 0.0) / 100.0)
        "°C" -> ((value?.replace(',', '.')?.toDoubleOrNull() ?: 0.0) / 100.0)
        else -> 0.0
    }.coerceIn(0.0, 1.0)

    Box(
        Modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(CircleShape)
            .background(style.outline),
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction.toFloat())
                .height(8.dp)
                .clip(CircleShape)
                .background(accent),
        )
    }
}

@Composable
private fun Sparkline(points: List<HistoryPointEntity>, accent: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val visible = points.takeLast(120)
        if (visible.size < 2) return@Canvas
        drawSeries(visible, accent, fill = false)
    }
}

@Composable
private fun AreaChart(points: List<HistoryPointEntity>, accent: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val visible = points.takeLast(160)
        if (visible.size < 2) return@Canvas
        drawSeries(visible, accent, fill = true)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSeries(
    points: List<HistoryPointEntity>,
    accent: Color,
    fill: Boolean,
) {
    val minValue = points.minOf { it.value }
    val maxValue = points.maxOf { it.value }
    val span = (maxValue - minValue).takeIf { it > 0.0 } ?: 1.0
    val startTime = points.first().capturedAtUtc
    val timeSpan = (points.last().capturedAtUtc - startTime).takeIf { it > 0 } ?: 1L
    val stroke = Stroke(width = 2f * density, cap = StrokeCap.Round)

    val line = Path()
    var started = false
    var previousTime = 0L
    for (point in points) {
        val x = ((point.capturedAtUtc - startTime).toFloat() / timeSpan) * size.width
        val y = size.height - (((point.value - minValue) / span) * (size.height - 4f) + 2f).toFloat()
        if (!started || point.capturedAtUtc - previousTime > GAP_MS) {
            line.moveTo(x, y)
            started = true
        } else {
            line.lineTo(x, y)
        }
        previousTime = point.capturedAtUtc
    }

    if (fill) {
        val area = Path().apply {
            addPath(line)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(
            area,
            Brush.verticalGradient(listOf(accent.copy(alpha = 0.28f), Color.Transparent)),
        )
    }

    drawPath(line, accent, style = stroke)
}

/** Карточка-заглушка в редакторе: показывает будущее место датчика. */
@Composable
fun EmptyCardSlot(
    modifier: Modifier = Modifier,
    label: String = "Добавить датчик",
    onClick: () -> Unit,
) {
    val style = LocalHdStyle.current
    Box(
        modifier
            .heightIn(min = 96.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(style.surface.copy(alpha = 0.5f))
            .border(1.dp, style.outline, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "+ $label",
            style = MaterialTheme.typography.labelLarge,
            color = style.textSecondary,
        )
    }
}

@Composable
fun WidgetLegend(title: String, subtitle: String?) {
    val style = LocalHdStyle.current
    Column {
        Text(title, style = MaterialTheme.typography.labelLarge, color = style.text)
        if (subtitle != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(subtitle, style = MaterialTheme.typography.labelMedium, color = style.textSecondary)
            }
        }
    }
}

@Suppress("unused")
private fun fractionOf(value: Double?, min: Double, max: Double): Double {
    if (value == null || max <= min) return 0.0
    return min(1.0, abs((value - min) / (max - min)))
}
