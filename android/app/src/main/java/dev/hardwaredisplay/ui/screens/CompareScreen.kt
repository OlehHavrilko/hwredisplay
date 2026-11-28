package dev.hardwaredisplay.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.hardwaredisplay.data.HistoryPointEntity
import dev.hardwaredisplay.ui.AppViewModel
import dev.hardwaredisplay.ui.components.SeriesChart
import dev.hardwaredisplay.ui.components.nearestPoint
import dev.hardwaredisplay.ui.components.seriesRange
import dev.hardwaredisplay.ui.format.MetricFormat
import dev.hardwaredisplay.ui.theme.Palette
import kotlinx.coroutines.delay

private val SERIES_COLORS = listOf(Palette.Accent, Palette.Series1, Palette.Series2)

@Composable
fun CompareScreen(viewModel: AppViewModel, modifier: Modifier = Modifier) {
    val catalog by viewModel.catalog.collectAsStateWithLifecycle()
    val selected by viewModel.compareSensors.collectAsStateWithLifecycle()
    val windowMs by viewModel.compareWindowMs.collectAsStateWithLifecycle()

    var points by remember { mutableStateOf<Map<String, List<HistoryPointEntity>>>(emptyMap()) }
    var cursor by remember { mutableStateOf<Float?>(null) }
    var windowStart by remember { mutableStateOf(System.currentTimeMillis() - windowMs) }

    LaunchedEffect(selected, windowMs) {
        while (true) {
            val now = System.currentTimeMillis()
            val loaded = selected.associateWith { viewModel.historyFor(it, windowMs) }
            points = loaded
            val recordedFrom = loaded.values.flatten().minOfOrNull { it.capturedAtUtc }
            windowStart = maxOf(now - windowMs, (recordedFrom ?: now) - 1_000L)
            delay(3_000)
        }
    }

    Column(
        modifier
            .fillMaxSize()
            .background(Palette.Background)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(5L, 15L, 60L).forEach { minutes ->
                val millis = minutes * 60_000L
                val isSelected = millis == windowMs
                Box(
                    Modifier
                        .height(40.dp)
                        .clip(CircleShape)
                        .background(if (isSelected) Palette.Raised else Palette.Card)
                        .border(1.dp, if (isSelected) Palette.Accent else Palette.Border, CircleShape)
                        .clickable { viewModel.setCompareWindow(millis); cursor = null }
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = minutes.toString() + " мин",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isSelected) Palette.Accent else Palette.TextSecondary,
                    )
                }
            }
        }

        Text(
            "Выберите до трёх датчиков",
            color = Palette.TextSecondary,
            fontSize = 12.sp,
        )

        val sensors = catalog?.sensors?.values.orEmpty()
            .sortedWith(compareBy({ it.deviceId }, { it.metricKey }))
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            sensors.forEach { sensor ->
                val isSelected = selected.contains(sensor.sensorId)
                Box(
                    Modifier
                        .height(38.dp)
                        .clip(CircleShape)
                        .background(if (isSelected) Palette.Raised else Palette.Card)
                        .border(1.dp, if (isSelected) Palette.Accent else Palette.Border, CircleShape)
                        .clickable { viewModel.toggleCompareSensor(sensor.sensorId) }
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        sensor.label,
                        color = if (isSelected) Palette.Accent else Palette.TextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                    )
                }
            }
        }

        if (selected.isEmpty()) {
            Text(
                "Ничего не выбрано. Нажмите на датчик выше или на карточку панели.",
                color = Palette.TextSecondary,
                style = MaterialTheme.typography.bodyMedium,
            )
            return@Column
        }

        val visibleSpan = maxOf(10_000L, System.currentTimeMillis() - windowStart)
        val cursorTime = cursor?.let { windowStart + (it * visibleSpan).toLong() }

        selected.forEachIndexed { index, sensorId ->
            val sensor = catalog?.sensors?.get(sensorId)
            val series = points[sensorId].orEmpty()
            val range = seriesRange(series, windowStart, visibleSpan)
            val color = SERIES_COLORS[index % SERIES_COLORS.size]
            val atCursor = cursorTime?.let { nearestPoint(series, it) }

            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
                    .background(Palette.Card)
                    .border(1.dp, Palette.Border, androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .height(8.dp)
                            .padding(end = 8.dp)
                            .fillMaxWidth(0.02f)
                            .clip(CircleShape)
                            .background(color),
                    )
                    Text(
                        sensor?.label ?: sensorId,
                        color = Palette.Text,
                        fontSize = 14.sp,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = atCursor?.let {
                            MetricFormat.withUnit(sensor?.unit.orEmpty(), it.value)
                        } ?: range?.let {
                            String.format("%.1f…%.1f %s", it.first, it.second, MetricFormat.unitName(sensor?.unit.orEmpty()))
                        } ?: "нет данных",
                        color = color,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }

                SeriesChart(
                    points = series,
                    color = color,
                    windowStartUtc = windowStart,
                    windowMs = visibleSpan,
                    cursorFraction = cursor,
                    onCursor = { cursor = it },
                )
            }
        }
    }
}
