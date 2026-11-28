package dev.hardwaredisplay.ui.screens

import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.hardwaredisplay.data.CardEntity
import dev.hardwaredisplay.data.GRID_COLUMNS
import dev.hardwaredisplay.data.HistoryPointEntity
import dev.hardwaredisplay.data.PresetEntity
import dev.hardwaredisplay.data.PresetSharing
import dev.hardwaredisplay.data.accentColor
import dev.hardwaredisplay.data.parseAccent
import dev.hardwaredisplay.data.themeKind
import dev.hardwaredisplay.data.widgetKind
import dev.hardwaredisplay.data.WidgetKind
import dev.hardwaredisplay.protocol.SensorUnit
import dev.hardwaredisplay.session.ConnectionState
import dev.hardwaredisplay.ui.AppViewModel
import dev.hardwaredisplay.ui.MetricTone
import dev.hardwaredisplay.ui.MetricUi
import dev.hardwaredisplay.ui.Screen
import dev.hardwaredisplay.ui.buildMetricUi
import dev.hardwaredisplay.ui.components.DashboardCard
import dev.hardwaredisplay.ui.connectionLabel
import dev.hardwaredisplay.ui.format.MetricFormat
import dev.hardwaredisplay.ui.theme.HdStyle
import dev.hardwaredisplay.ui.theme.HdTheme
import dev.hardwaredisplay.ui.theme.LocalHdStyle
import dev.hardwaredisplay.ui.theme.Palette
import dev.hardwaredisplay.ui.theme.styleFor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PanelScreen(viewModel: AppViewModel, modifier: Modifier = Modifier) {
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    val catalog by viewModel.catalog.collectAsStateWithLifecycle()
    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
    val host by viewModel.activeHost.collectAsStateWithLifecycle()
    val presets by viewModel.presets.collectAsStateWithLifecycle()
    val preset by viewModel.activePreset.collectAsStateWithLifecycle()
    val cards by viewModel.cards.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()

    val style = styleFor(
        preset?.themeKind ?: dev.hardwaredisplay.data.ThemeKind.DARK,
        parseAccent(preset?.accent) ?: Palette.Accent,
    )
    val context = LocalContext.current

    var showPresets by remember { mutableStateOf(false) }

    val now by produceState(SystemClock.elapsedRealtime()) {
        while (true) {
            value = SystemClock.elapsedRealtime()
            delay(1_000)
        }
    }

    val chartIds = remember(cards) {
        cards.filter { it.widgetKind == WidgetKind.CHART || it.widgetKind == WidgetKind.SPARK }
            .map { it.sensorId }
            .distinct()
    }
    val history by produceState(
        initialValue = emptyMap<String, List<HistoryPointEntity>>(),
        host?.hostId,
        chartIds,
    ) {
        value = emptyMap()
        if (chartIds.isNotEmpty()) {
            while (true) {
                value = chartIds.associateWith { viewModel.historyFor(it, 15 * 60_000L) }
                delay(5_000)
            }
        }
    }

    fun metricOf(card: CardEntity): MetricUi {
        val sensor = catalog?.sensors?.get(card.sensorId)
        val deviceLabel = sensor?.let { catalog?.devices?.get(it.deviceId)?.label }
        val reading = telemetry?.readings?.get(card.sensorId)
        val ui = buildMetricUi(
            sensor = sensor,
            reading = reading,
            deviceLabel = deviceLabel,
            connection = connection,
            nowElapsedMs = now,
            receivedAtElapsedMs = telemetry?.receivedAtUptimeMs,
            lastSampleUtcMs = telemetry?.capturedAtUtcMs,
        )

        val title = card.label ?: ui.title
        return ui.copy(title = title)
    }

    HdTheme(style) {
        Column(
            modifier
                .fillMaxSize()
                .background(style.background),
        ) {
            Header(
                hostLabel = host?.label ?: "ПК не выбран",
                connection = connection,
                onOpenHosts = { viewModel.navigate(Screen.Connect) },
                onOpenPresets = { showPresets = true },
                onOpenEditor = {
                    viewModel.startEdit(preset)
                    viewModel.navigate(Screen.Editor)
                },
                onOpenCompare = { viewModel.navigate(Screen.Compare) },
                onToggleKeepScreen = viewModel::toggleKeepScreenOn,
            )

            PresetBar(
                presets = presets,
                activePresetId = preset?.presetId,
                onSelect = viewModel::selectPreset,
                onNew = {
                    viewModel.startNewPreset()
                    viewModel.navigate(Screen.Editor)
                },
            )

            if (notice != null) {
                NoticeBanner(text = notice!!, style = style, onDismiss = viewModel::clearNotice)
            }

            LinkBanner(connection = connection, telemetry = telemetry, style = style) {
                if (connection is ConnectionState.AccessDenied || connection is ConnectionState.TrustFailed) {
                    viewModel.navigate(Screen.Connect)
                } else {
                    viewModel.reconnect()
                }
            }

            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp)
                    .padding(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (cards.isEmpty()) {
                    EmptyPanel(style) {
                        viewModel.startEdit(preset)
                        viewModel.navigate(Screen.Editor)
                    }
                } else {
                    CardGrid(
                        cards = cards,
                        preset = preset,
                        metricOf = ::metricOf,
                        history = history,
                        fontScale = preset?.fontScale ?: 1f,
                        onTap = { sensorId ->
                            if (sensorId !in viewModel.compareSensors.value) {
                                viewModel.toggleCompareSensor(sensorId)
                            }
                            viewModel.navigate(Screen.Compare)
                        },
                        onLongPress = { cardId ->
                            viewModel.startEdit(preset, cardId)
                            viewModel.navigate(Screen.Editor)
                        },
                    )
                }
            }
        }

        if (showPresets) {
            PresetsSheet(
                presets = presets,
                activePresetId = preset?.presetId,
                onSelect = viewModel::selectPreset,
                onEdit = {
                    viewModel.startEdit(it)
                    showPresets = false
                    viewModel.navigate(Screen.Editor)
                },
                onDuplicate = viewModel::duplicatePreset,
                onDelete = viewModel::deletePreset,
                onCreate = {
                    showPresets = false
                    viewModel.startNewPreset()
                    viewModel.navigate(Screen.Editor)
                },
                onExport = { target ->
                    showPresets = false
                    viewModel.exportPreset(target) { json, name ->
                        PresetSharing.share(context, json, name)
                    }
                },
                onImport = { json ->
                    showPresets = false
                    viewModel.importPreset(json)
                },
                onDismiss = { showPresets = false },
            )
        }
    }
}

@Composable
private fun Header(
    hostLabel: String,
    connection: ConnectionState,
    onOpenHosts: () -> Unit,
    onOpenPresets: () -> Unit,
    onOpenEditor: () -> Unit,
    onOpenCompare: () -> Unit,
    onToggleKeepScreen: () -> Unit,
) {
    val style = LocalHdStyle.current
    var menuOpen by remember { mutableStateOf(false) }

    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 10.dp, top = 10.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(
            Modifier
                .weight(1f)
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onOpenHosts)
                .padding(vertical = 4.dp),
        ) {
            Text(
                text = hostLabel,
                style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                color = style.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "Сменить ПК",
                style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                color = style.textSecondary,
            )
        }

        ConnectionPill(connection = connection, style = style)

        Box {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(style.raised)
                    .border(1.dp, style.outline, CircleShape)
                    .clickable { menuOpen = true },
                contentAlignment = Alignment.Center,
            ) {
                Text("⋮", color = style.text, fontWeight = FontWeight.Bold, fontSize = 20.sp)
            }

            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                MenuRow("Пресеты и файлы") { menuOpen = false; onOpenPresets() }
                MenuRow("Редактор панели") { menuOpen = false; onOpenEditor() }
                MenuRow("Сравнение графиков") { menuOpen = false; onOpenCompare() }
                MenuRow("Не гасить экран") { menuOpen = false; onToggleKeepScreen() }
                MenuRow("Подключение и ПК") { menuOpen = false; onOpenHosts() }
            }
        }
    }
}

@Composable
private fun ConnectionPill(connection: ConnectionState, style: HdStyle) {
    val (label, tone) = when (connection) {
        is ConnectionState.Live -> "В эфире" to style.accent
        is ConnectionState.Connecting -> "Подключение…" to style.textSecondary
        is ConnectionState.Lost -> "Связь потеряна" to Color(0xFFFFCF79)
        is ConnectionState.NoHost, is ConnectionState.Stopped -> "Не подключено" to style.textSecondary
        else -> connectionLabel(connection) to Color(0xFFFFCF79)
    }

    Row(
        Modifier
            .clip(CircleShape)
            .background(style.raised)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(tone))
        Text(
            text = label,
            style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
            color = style.textSecondary,
            maxLines = 1,
        )
    }
}

@Composable
private fun PresetBar(
    presets: List<PresetEntity>,
    activePresetId: String?,
    onSelect: (String) -> Unit,
    onNew: () -> Unit,
) {
    val style = LocalHdStyle.current
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        presets.forEach { preset ->
            val active = preset.presetId == activePresetId
            Box(
                Modifier
                    .heightIn(min = 40.dp)
                    .clip(CircleShape)
                    .background(if (active) style.raised else style.surface)
                    .border(
                        1.dp,
                        if (active) parseAccent(preset.accent) ?: style.accent else style.outline,
                        CircleShape,
                    )
                    .clickable { onSelect(preset.presetId) }
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = preset.name,
                    style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                    color = if (active) style.text else style.textSecondary,
                    maxLines = 1,
                )
            }
        }

        Box(
            Modifier
                .heightIn(min = 40.dp)
                .clip(CircleShape)
                .border(1.dp, style.outline, CircleShape)
                .clickable(onClick = onNew)
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("+", color = style.textSecondary, fontSize = 18.sp)
        }
    }
}

@Composable
private fun CardGrid(
    cards: List<CardEntity>,
    preset: PresetEntity?,
    metricOf: (CardEntity) -> MetricUi,
    history: Map<String, List<HistoryPointEntity>>,
    fontScale: Float,
    onTap: (String) -> Unit,
    onLongPress: (String) -> Unit,
) {
    val rows = remember(cards) { packRows(cards) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        rows.forEach { row ->
            val tall = row.any { it.tall }
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(if (tall) 190.dp else 96.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                row.forEach { card ->
                    val ui = metricOf(card)
                    val points = history[card.sensorId]
                    DashboardCard(
                        title = ui.title,
                        subtitle = ui.subtitle,
                        value = ui.value,
                        unit = ui.unit,
                        note = ui.note,
                        tone = ui.tone,
                        kind = card.widgetKind,
                        accent = card.accentColor(preset),
                        points = points,
                        tall = card.tall,
                        fontScale = fontScale,
                        modifier = Modifier
                            .weight(card.span.toFloat())
                            .fillMaxHeight(),
                        onTap = { onTap(card.sensorId) },
                        onLongPress = { onLongPress(card.cardId) },
                    )
                }

                val used = row.sumOf { it.span }
                if (used < GRID_COLUMNS) {
                    Spacer(Modifier.weight((GRID_COLUMNS - used).toFloat()))
                }
            }
        }
    }
}

@Composable
private fun NoticeBanner(text: String, style: HdStyle, onDismiss: () -> Unit) {
    LaunchedEffect(text) {
        delay(4_000)
        onDismiss()
    }

    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(style.raised)
            .border(1.dp, style.accent.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
            color = style.text,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onDismiss) { Text("ОК", color = style.accent) }
    }
}

@Composable
private fun LinkBanner(
    connection: ConnectionState,
    telemetry: dev.hardwaredisplay.session.TelemetryView?,
    style: HdStyle,
    onAction: () -> Unit,
) {
    val down = connection is ConnectionState.Lost ||
        connection is ConnectionState.Failed ||
        connection is ConnectionState.AccessDenied ||
        connection is ConnectionState.TrustFailed ||
        connection is ConnectionState.Incompatible

    if (!down) return

    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(style.raised)
            .border(1.dp, Color(0xFFFFCF79), RoundedCornerShape(12.dp))
            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = buildString {
                append(connectionLabel(connection))
                telemetry?.let { append(", последний замер " + MetricFormat.clockTime(it.capturedAtUtcMs)) }
            },
            style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
            color = Color(0xFFFFCF79),
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onAction) {
            Text(
                if (connection is ConnectionState.AccessDenied || connection is ConnectionState.TrustFailed) "Сопрячь" else "Повторить",
                color = style.accent,
            )
        }
    }
}

@Composable
private fun EmptyPanel(style: HdStyle, onBuild: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Панель пока пустая", color = style.text, fontWeight = FontWeight.SemiBold)
        Text(
            "Соберите раскладку из датчиков ПК: размер, вид и цвет каждой карточки.",
            color = style.textSecondary,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
        Box(
            Modifier
                .clip(CircleShape)
                .background(style.accent)
                .clickable(onClick = onBuild)
                .padding(horizontal = 22.dp, vertical = 12.dp),
        ) {
            Text("Собрать панель", color = style.background, fontWeight = FontWeight.SemiBold)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PresetsSheet(
    presets: List<PresetEntity>,
    activePresetId: String?,
    onSelect: (String) -> Unit,
    onEdit: (PresetEntity) -> Unit,
    onDuplicate: (PresetEntity) -> Unit,
    onDelete: (PresetEntity) -> Unit,
    onCreate: () -> Unit,
    onExport: (PresetEntity) -> Unit,
    onImport: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val style = LocalHdStyle.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val json = PresetSharing.read(context, uri)
            if (json != null) onImport(json)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = style.surface,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "Пресеты",
                style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                color = style.text,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                "Пресет — это раскладка и оформление. Его можно выгрузить в файл и поделиться.",
                style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                color = style.textSecondary,
            )

            presets.forEach { preset ->
                val active = preset.presetId == activePresetId
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (active) style.raised else style.background)
                        .border(1.dp, if (active) style.accent else style.outline, RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        preset.name,
                        color = style.text,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        SmallAction("Открыть") { onSelect(preset.presetId); onDismiss() }
                        SmallAction("Изменить") { onEdit(preset) }
                        SmallAction("Копия") { onDuplicate(preset) }
                        SmallAction("Файл") { onExport(preset) }
                        SmallAction("Удалить") { onDelete(preset) }
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryAction("Новый пресет", style) { onCreate() }
                SecondaryAction("Импорт из файла", style) {
                    scope.launch { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }
                }
            }
        }
    }
}

@Composable
private fun MenuRow(text: String, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(text) }, onClick = onClick)
}

@Composable
private fun SmallAction(text: String, onClick: () -> Unit) {
    val style = LocalHdStyle.current
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 6.dp),
    ) {
        Text(
            text,
            style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
            color = style.textSecondary,
        )
    }
}

@Composable
private fun PrimaryAction(text: String, style: HdStyle, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(CircleShape)
            .background(style.accent)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 11.dp),
    ) {
        Text(text, color = style.background, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SecondaryAction(text: String, style: HdStyle, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(CircleShape)
            .border(1.dp, style.outline, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 11.dp),
    ) {
        Text(text, color = style.text)
    }
}

/** Раскладка «строками»: карточки идут по порядку и занимают выбранное число колонок. */
internal fun packRows(cards: List<CardEntity>): List<List<CardEntity>> {
    val rows = mutableListOf<List<CardEntity>>()
    var row = mutableListOf<CardEntity>()
    var used = 0

    for (card in cards) {
        val span = card.span.coerceIn(1, GRID_COLUMNS)
        if (used + span > GRID_COLUMNS && row.isNotEmpty()) {
            rows += row
            row = mutableListOf()
            used = 0
        }
        row += card
        used += span
    }

    if (row.isNotEmpty()) {
        rows += row
    }

    return rows
}
