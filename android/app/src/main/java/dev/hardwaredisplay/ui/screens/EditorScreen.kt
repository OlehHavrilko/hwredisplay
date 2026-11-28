package dev.hardwaredisplay.ui.screens

import android.os.SystemClock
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.hardwaredisplay.data.CardEntity
import dev.hardwaredisplay.data.GRID_COLUMNS
import dev.hardwaredisplay.data.HistoryPointEntity
import dev.hardwaredisplay.data.PresetEntity
import dev.hardwaredisplay.data.ThemeKind
import dev.hardwaredisplay.data.WidgetKind
import dev.hardwaredisplay.data.accentColor
import dev.hardwaredisplay.data.formatAccent
import dev.hardwaredisplay.data.parseAccent
import dev.hardwaredisplay.data.widgetKind
import dev.hardwaredisplay.protocol.SensorDto
import dev.hardwaredisplay.ui.AppViewModel
import dev.hardwaredisplay.ui.CardDraft
import dev.hardwaredisplay.ui.MetricUi
import dev.hardwaredisplay.ui.PresetDraft
import dev.hardwaredisplay.ui.Screen
import dev.hardwaredisplay.ui.buildMetricUi
import dev.hardwaredisplay.ui.components.DashboardCard
import dev.hardwaredisplay.ui.components.EmptyCardSlot
import dev.hardwaredisplay.ui.format.MetricFormat
import dev.hardwaredisplay.ui.theme.HdStyle
import dev.hardwaredisplay.ui.theme.HdTheme
import dev.hardwaredisplay.ui.theme.LocalHdStyle
import dev.hardwaredisplay.ui.theme.Palette
import dev.hardwaredisplay.ui.theme.styleFor
import kotlinx.coroutines.delay

private val ACCENTS = listOf(
    "#D4F86E", "#8FE388", "#71D6E7", "#6FB7FF",
    "#C2A7FF", "#FF9EDB", "#FFCF79", "#FF8C8C",
)

private val WIDGET_LABELS = mapOf(
    WidgetKind.NUMBER to "Число",
    WidgetKind.GAUGE to "Дуга",
    WidgetKind.BAR to "Полоса",
    WidgetKind.CHART to "График",
    WidgetKind.SPARK to "Спарклайн",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(viewModel: AppViewModel, modifier: Modifier = Modifier) {
    val draft by viewModel.draft.collectAsStateWithLifecycle()
    val catalog by viewModel.catalog.collectAsStateWithLifecycle()
    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    val presets by viewModel.presets.collectAsStateWithLifecycle()
    val focus by viewModel.editorFocus.collectAsStateWithLifecycle()

    var editingCardId by remember { mutableStateOf<String?>(null) }
    var pickingFor by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(focus) {
        if (focus != null) {
            editingCardId = focus
            viewModel.clearEditorFocus()
        }
    }

    val current = draft
    if (current == null) {
        Column(
            modifier
                .fillMaxSize()
                .background(Palette.Background)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Пресет не открыт", color = Palette.Text)
            EditorButton("Изменить текущий", true) {
                viewModel.startEdit(presets.firstOrNull())
            }
            EditorButton("Создать новый", false) { viewModel.startNewPreset() }
        }
        return
    }

    val style = styleFor(current.theme, parseAccent(current.accent) ?: Palette.Accent)
    val now by produceState(SystemClock.elapsedRealtime()) {
        while (true) {
            value = SystemClock.elapsedRealtime()
            delay(1_000)
        }
    }

    fun metricFor(card: CardDraft): MetricUi {
        val sensor = catalog?.sensors?.get(card.sensorId)
        val deviceLabel = sensor?.let { catalog?.devices?.get(it.deviceId)?.label }
        val ui = buildMetricUi(
            sensor = sensor,
            reading = telemetry?.readings?.get(card.sensorId),
            deviceLabel = deviceLabel,
            connection = connection,
            nowElapsedMs = now,
            receivedAtElapsedMs = telemetry?.receivedAtUptimeMs,
            lastSampleUtcMs = telemetry?.capturedAtUtcMs,
        )
        return ui.copy(title = card.label ?: ui.title)
    }

    HdTheme(style) {
        Column(
            modifier
                .fillMaxSize()
                .background(style.background)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = if (current.presetId == null) "Новый пресет" else "Редактор пресета",
                        color = style.text,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 18.sp,
                    )
                    Text(
                        text = "${current.cards.size} карточек · сетка $GRID_COLUMNS колонки",
                        color = style.textSecondary,
                        fontSize = 12.sp,
                    )
                }
                EditorButton("Готово", true) { viewModel.saveDraft() }
            }

            OutlinedTextField(
                value = current.name,
                onValueChange = viewModel::draftRename,
                label = { Text("Название пресета") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )

            SectionTitle("Раскладка", style)
            PreviewGrid(
                draft = current,
                preset = null,
                style = style,
                metricFor = ::metricFor,
                onCard = { editingCardId = it },
            )
            EditorButton("Добавить карточку", false) { pickingFor = "+" }

            if (current.cards.isNotEmpty()) {
                SectionTitle("Порядок карточек", style)
                current.cards.forEachIndexed { index, card ->
                    OrderRow(
                        index = index,
                        title = card.label ?: catalog?.sensors?.get(card.sensorId)?.label ?: "Датчик недоступен",
                        style = style,
                        canUp = index > 0,
                        canDown = index < current.cards.lastIndex,
                        onUp = { viewModel.draftMove(card.cardId, -1) },
                        onDown = { viewModel.draftMove(card.cardId, 1) },
                        onEdit = { editingCardId = card.cardId },
                        onRemove = { viewModel.draftRemove(card.cardId) },
                    )
                }
            }

            SectionTitle("Оформление", style)
            ThemePicker(current.theme) { viewModel.draftSetTheme(it) }
            AccentPicker(current.accent, style) { viewModel.draftSetAccent(it) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Масштаб текста", color = style.textSecondary, fontSize = 12.sp)
                Slider(
                    value = current.fontScale,
                    onValueChange = viewModel::draftSetFontScale,
                    valueRange = 0.8f..1.35f,
                    modifier = Modifier.weight(1f),
                )
                Text(String.format("%.2f", current.fontScale), color = style.text, fontSize = 12.sp)
            }

            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                EditorButton("Сохранить", true) { viewModel.saveDraft() }
                EditorButton("Копия", false) { viewModel.saveDraft(copy = true) }
                EditorButton("Отмена", false) {
                    viewModel.discardDraft()
                    viewModel.back()
                }
            }
            if (current.presetId != null) {
                TextButton(onClick = {
                    presets.firstOrNull { it.presetId == current.presetId }?.let(viewModel::deletePreset)
                }) {
                    Text("Удалить пресет", color = Color(0xFFFF8C8C))
                }
            }
        }

        val editing = current.cards.firstOrNull { it.cardId == editingCardId }
        if (editing != null) {
            CardEditorSheet(
                card = editing,
                sensor = catalog?.sensors?.get(editing.sensorId),
                style = style,
                onChange = { transform -> viewModel.draftUpdateCard(editing.cardId, transform) },
                onPickSensor = { pickingFor = editing.cardId },
                onRemove = {
                    viewModel.draftRemove(editing.cardId)
                    editingCardId = null
                },
                onDismiss = { editingCardId = null },
            )
        }

        if (pickingFor != null) {
            SensorPickerDialog(
                sensors = viewModel.sensorsForSelection(),
                deviceLabels = catalog?.devices?.mapValues { it.value.label }.orEmpty(),
                style = style,
                onDismiss = { pickingFor = null },
                onPick = { sensor ->
                    val target = pickingFor
                    if (target == "+") {
                        viewModel.draftAddSensor(sensor)
                    } else if (target != null) {
                        viewModel.draftUpdateCard(target) { card ->
                            card.copy(
                                sensorId = sensor.sensorId,
                                deviceKind = catalog?.devices?.get(sensor.deviceId)?.kind.orEmpty(),
                                metricKey = sensor.metricKey,
                            )
                        }
                    }
                    pickingFor = null
                },
            )
        }
    }
}

@Composable
private fun PreviewGrid(
    draft: PresetDraft,
    preset: PresetEntity?,
    style: HdStyle,
    metricFor: (CardDraft) -> MetricUi,
    onCard: (String) -> Unit,
) {
    val rows = remember(draft.cards) { packDraftRows(draft.cards) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEach { row ->
            val tall = row.any { it.tall }
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(if (tall) 178.dp else 92.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                row.forEach { card ->
                    val ui = metricFor(card)
                    Box(Modifier.weight(card.span.toFloat()).fillMaxHeight()) {
                        DashboardCard(
                            title = ui.title,
                            subtitle = ui.subtitle,
                            value = ui.value,
                            unit = ui.unit,
                            note = ui.note,
                            tone = ui.tone,
                            kind = card.widget,
                            accent = parseAccent(card.accent ?: draft.accent) ?: style.accent,
                            points = null,
                            tall = card.tall,
                            fontScale = draft.fontScale,
                            modifier = Modifier.fillMaxSize(),
                            onTap = { onCard(card.cardId) },
                        )
                    }
                }
                val used = row.sumOf { it.span }
                if (used < GRID_COLUMNS) {
                    Spacer(Modifier.weight((GRID_COLUMNS - used).toFloat()))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CardEditorSheet(
    card: CardDraft,
    sensor: SensorDto?,
    style: HdStyle,
    onChange: ((CardDraft) -> CardDraft) -> Unit,
    onPickSensor: () -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = style.surface) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = sensor?.label ?: "Датчик недоступен",
                color = style.text,
                fontWeight = FontWeight.SemiBold,
                fontSize = 18.sp,
            )
            Text(
                text = sensor?.let { MetricFormat.unitName(it.unit) + " · " + it.metricKey } ?: "Выберите датчик",
                color = style.textSecondary,
                fontSize = 12.sp,
            )
            EditorButton("Заменить датчик", false, onPickSensor)

            SectionTitle("Вид карточки", style)
            ChipRow(
                values = WidgetKind.entries,
                selected = card.widget,
                label = { WIDGET_LABELS[it] ?: it.name },
                style = style,
            ) { kind -> onChange { it.copy(widget = kind) } }

            SectionTitle("Ширина", style)
            ChipRow(
                values = (1..GRID_COLUMNS).toList(),
                selected = card.span,
                label = { "$it / $GRID_COLUMNS" },
                style = style,
            ) { span -> onChange { it.copy(span = span) } }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Высокая карточка", color = style.text, modifier = Modifier.weight(1f))
                Toggle(card.tall, style) { onChange { c -> c.copy(tall = it) } }
            }

            SectionTitle("Акцент", style)
            AccentPicker(card.accent ?: style.accent.let(::formatAccent), style) { hex ->
                onChange { it.copy(accent = hex) }
            }

            OutlinedTextField(
                value = card.label.orEmpty(),
                onValueChange = { text -> onChange { it.copy(label = text.ifBlank { null }) } },
                label = { Text("Своя подпись") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )

            OutlinedTextField(
                value = card.unit.orEmpty(),
                onValueChange = { text -> onChange { it.copy(unit = text.ifBlank { null }) } },
                label = { Text("Своя единица") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )

            SectionTitle("Знаков после запятой", style)
            ChipRow(
                values = listOf<Int?>(null, 0, 1, 2),
                selected = card.decimals,
                label = { it?.toString() ?: "Авто" },
                style = style,
            ) { decimals -> onChange { it.copy(decimals = decimals) } }

            TextButton(onClick = onRemove) {
                Text("Убрать карточку", color = Color(0xFFFF8C8C))
            }
            EditorButton("Готово", true, onDismiss)
        }
    }
}

@Composable
private fun OrderRow(
    index: Int,
    title: String,
    style: HdStyle,
    canUp: Boolean,
    canDown: Boolean,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(style.surface)
            .border(1.dp, style.outline, RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            (index + 1).toString(),
            color = style.textSecondary,
            fontSize = 11.sp,
            modifier = Modifier.padding(end = 8.dp),
        )
        Text(
            title,
            color = style.text,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onEdit),
        )
        OrderButton("↑", enabled = canUp, style = style, onClick = onUp)
        OrderButton("↓", enabled = canDown, style = style, onClick = onDown)
        OrderButton("✕", enabled = true, style = style, onClick = onRemove)
    }
}

@Composable
private fun OrderButton(text: String, enabled: Boolean, style: HdStyle, onClick: () -> Unit) {
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = if (enabled) style.text else style.textSecondary.copy(alpha = 0.35f),
            fontSize = 15.sp,
        )
    }
}

@Composable
private fun SensorPickerDialog(
    sensors: List<SensorDto>,
    deviceLabels: Map<String, String>,
    style: HdStyle,
    onDismiss: () -> Unit,
    onPick: (SensorDto) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(sensors, query) {
        val text = query.trim().lowercase()
        if (text.isEmpty()) sensors else sensors.filter {
            it.label.lowercase().contains(text) ||
                it.metricKey.lowercase().contains(text) ||
                (deviceLabels[it.deviceId] ?: "").lowercase().contains(text)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = style.surface,
        title = { Text("Выберите датчик", color = style.text) },
        text = {
            Column(
                Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Поиск") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                filtered.forEach { sensor ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onPick(sensor) }
                            .padding(10.dp),
                    ) {
                        Text(sensor.label, color = style.text, fontSize = 14.sp)
                        Text(
                            (deviceLabels[sensor.deviceId] ?: sensor.deviceId) + " · " + MetricFormat.unitName(sensor.unit),
                            color = style.textSecondary,
                            fontSize = 11.sp,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Закрыть", color = style.accent) }
        },
    )
}

@Composable
private fun ThemePicker(selected: ThemeKind, onSelect: (ThemeKind) -> Unit) {
    val style = LocalHdStyle.current
    val labels = mapOf(
        ThemeKind.DARK to "Тёмная",
        ThemeKind.AMOLED to "Чёрная",
        ThemeKind.LIGHT to "Светлая",
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ThemeKind.entries.forEach { theme ->
            val active = theme == selected
            Box(
                Modifier
                    .clip(CircleShape)
                    .background(if (active) style.raised else style.surface)
                    .border(1.dp, if (active) style.accent else style.outline, CircleShape)
                    .clickable { onSelect(theme) }
                    .padding(horizontal = 14.dp, vertical = 9.dp),
            ) {
                Text(labels[theme] ?: theme.name, color = if (active) style.text else style.textSecondary, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun AccentPicker(current: String, style: HdStyle, onPick: (String) -> Unit) {
    var hex by remember(current) { mutableStateOf(current) }
    val valid = parseAccent(hex) != null

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ACCENTS.forEach { accent ->
                val color = parseAccent(accent) ?: style.accent
                val active = accent.equals(current, ignoreCase = true)
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(color)
                        .border(2.dp, if (active) style.text else Color.Transparent, CircleShape)
                        .clickable { onPick(accent); hex = accent },
                )
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = hex,
                onValueChange = { text ->
                    hex = text.uppercase()
                    parseAccent(hex)?.let { onPick(hex) }
                },
                label = { Text("Свой цвет, #RRGGBB") },
                isError = !valid,
                modifier = Modifier.weight(1f),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
            )
            Box(
                Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(parseAccent(hex) ?: style.outline),
            )
        }
    }
}

@Composable
private fun <T> ChipRow(
    values: List<T>,
    selected: T,
    label: (T) -> String,
    style: HdStyle,
    onSelect: (T) -> Unit,
) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        values.forEach { value ->
            val active = value == selected
            Box(
                Modifier
                    .clip(CircleShape)
                    .background(if (active) style.accent else style.surface)
                    .border(1.dp, if (active) style.accent else style.outline, CircleShape)
                    .clickable { onSelect(value) }
                    .padding(horizontal = 13.dp, vertical = 8.dp),
            ) {
                Text(
                    label(value),
                    color = if (active) style.background else style.textSecondary,
                    fontSize = 12.sp,
                )
            }
        }
    }
}

@Composable
private fun Toggle(checked: Boolean, style: HdStyle, onChange: (Boolean) -> Unit) {
    Box(
        Modifier
            .size(width = 52.dp, height = 30.dp)
            .clip(CircleShape)
            .background(if (checked) style.accent else style.outline)
            .clickable { onChange(!checked) }
            .padding(3.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(if (checked) style.background else style.surface),
        )
    }
}

@Composable
private fun SectionTitle(text: String, style: HdStyle) {
    Text(
        text = text.uppercase(),
        color = style.textSecondary,
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
    )
}

@Composable
private fun EditorButton(text: String, primary: Boolean, onClick: () -> Unit) {
    val style = LocalHdStyle.current
    Box(
        Modifier
            .clip(CircleShape)
            .background(if (primary) style.accent else style.surface)
            .border(1.dp, if (primary) style.accent else style.outline, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Text(
            text,
            color = if (primary) style.background else style.text,
            fontWeight = if (primary) FontWeight.SemiBold else FontWeight.Normal,
            fontSize = 13.sp,
        )
    }
}

/** Та же раскладка строк, что и на панели, но для черновика. */
internal fun packDraftRows(cards: List<CardDraft>): List<List<CardDraft>> {
    val rows = mutableListOf<List<CardDraft>>()
    var row = mutableListOf<CardDraft>()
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
