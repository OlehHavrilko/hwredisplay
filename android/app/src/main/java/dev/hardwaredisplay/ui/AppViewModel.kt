package dev.hardwaredisplay.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.hardwaredisplay.HardwareDisplayApp
import dev.hardwaredisplay.data.CardEntity
import dev.hardwaredisplay.data.DEFAULT_ACCENT
import dev.hardwaredisplay.data.GRID_COLUMNS
import dev.hardwaredisplay.data.HistoryPointEntity
import dev.hardwaredisplay.data.HostEntity
import dev.hardwaredisplay.data.PresetEntity
import dev.hardwaredisplay.data.PresetImport
import dev.hardwaredisplay.data.ThemeKind
import dev.hardwaredisplay.data.WidgetKind
import dev.hardwaredisplay.data.decodePreset
import dev.hardwaredisplay.data.encodePreset
import dev.hardwaredisplay.data.themeKind
import dev.hardwaredisplay.data.widgetKind
import dev.hardwaredisplay.protocol.Invite
import dev.hardwaredisplay.protocol.InviteParse
import dev.hardwaredisplay.protocol.SensorDto
import dev.hardwaredisplay.session.CatalogModel
import dev.hardwaredisplay.session.ConnectionState
import dev.hardwaredisplay.session.PairOutcome
import dev.hardwaredisplay.session.SessionRepository
import dev.hardwaredisplay.session.TelemetryView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

sealed interface Screen {
    data object Connect : Screen
    data object Scanner : Screen
    data object Manual : Screen
    data object Panel : Screen
    data object Compare : Screen
    data object Editor : Screen
}

sealed interface PairUiState {
    data object Idle : PairUiState
    data object Working : PairUiState
    data class Message(val text: String) : PairUiState
}

data class CardDraft(
    val cardId: String,
    val sensorId: String,
    val deviceKind: String,
    val metricKey: String,
    val widget: WidgetKind = WidgetKind.NUMBER,
    val span: Int = 2,
    val tall: Boolean = false,
    val accent: String? = null,
    val label: String? = null,
    val decimals: Int? = null,
    val unit: String? = null,
)

data class PresetDraft(
    val presetId: String?,
    val name: String,
    val theme: ThemeKind = ThemeKind.DARK,
    val accent: String = DEFAULT_ACCENT,
    val fontScale: Float = 1f,
    val roomy: Boolean = false,
    val cards: List<CardDraft> = emptyList(),
)

data class CompareRow(
    val sensorId: String,
    val title: String,
    val unit: String,
    val colorIndex: Int,
    val points: List<HistoryPointEntity>,
)

class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as HardwareDisplayApp
    private val repository: SessionRepository = app.repository
    private val database = app.database
    private val settings = app.settings

    val connection: StateFlow<ConnectionState> = repository.connection
    val catalog: StateFlow<CatalogModel?> = repository.catalog
    val telemetry: StateFlow<TelemetryView?> = repository.telemetry

    private val _stack = MutableStateFlow<List<Screen>>(listOf(Screen.Connect))
    val stack: StateFlow<List<Screen>> = _stack.asStateFlow()

    private val _pairState = MutableStateFlow<PairUiState>(PairUiState.Idle)
    val pairState: StateFlow<PairUiState> = _pairState.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    private val _activePresetId = MutableStateFlow<String?>(null)
    val activePresetId: StateFlow<String?> = _activePresetId.asStateFlow()

    private val _draft = MutableStateFlow<PresetDraft?>(null)
    val draft: StateFlow<PresetDraft?> = _draft.asStateFlow()

    private val _editorFocus = MutableStateFlow<String?>(null)
    val editorFocus: StateFlow<String?> = _editorFocus.asStateFlow()

    private val _compareWindowMs = MutableStateFlow(15 * 60_000L)
    val compareWindowMs: StateFlow<Long> = _compareWindowMs.asStateFlow()

    private val _compareSensors = MutableStateFlow<List<String>>(emptyList())
    val compareSensors: StateFlow<List<String>> = _compareSensors.asStateFlow()

    val hosts: StateFlow<List<HostEntity>> = repository.hosts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val activeHostId: StateFlow<String?> = settings.activeHostId
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val keepScreenOn: StateFlow<Boolean> = settings.keepScreenOn
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun toggleKeepScreenOn() {
        viewModelScope.launch { settings.setKeepScreenOn(!keepScreenOn.value) }
    }

    val activeHost: StateFlow<HostEntity?> = activeHostId
        .filterNotNull()
        .flatMapLatest { id -> database.hosts().observe(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val presets: StateFlow<List<PresetEntity>> = activeHostId
        .filterNotNull()
        .flatMapLatest { id -> database.presets().observePresets(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val cards: StateFlow<List<CardEntity>> = _activePresetId
        .filterNotNull()
        .flatMapLatest { presetId -> database.presets().observeCards(presetId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val activePreset: StateFlow<PresetEntity?> = _activePresetId
        .filterNotNull()
        .flatMapLatest { presetId -> database.presets().observePreset(presetId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        viewModelScope.launch {
            val hostId = settings.activeHostId.first()
            if (hostId == null) {
                setStack(listOf(Screen.Connect))
            } else {
                setStack(listOf(Screen.Panel))
                repository.start()
            }
        }

        viewModelScope.launch {
            presets.collect { list ->
                val hostId = activeHostId.value ?: return@collect
                if (list.isEmpty()) {
                    _activePresetId.value = null
                    return@collect
                }
                val stored = settings.activePresetId(hostId)
                val chosen = list.firstOrNull { it.presetId == stored } ?: list.first()
                if (_activePresetId.value != chosen.presetId) {
                    _activePresetId.value = chosen.presetId
                }
                if (stored != chosen.presetId) {
                    settings.setActivePreset(hostId, chosen.presetId)
                }
            }
        }
    }

    override fun onCleared() {
        repository.pause()
        super.onCleared()
    }

    fun onResume() = repository.resume()

    fun onPause() = repository.pause()

    fun navigate(screen: Screen) {
        if (_stack.value.lastOrNull() == screen) return
        setStack(_stack.value + screen)
    }

    fun back(): Boolean {
        val current = _stack.value
        if (current.size <= 1) {
            return false
        }
        setStack(current.dropLast(1))
        return true
    }

    fun goToPanel() = setStack(listOf(Screen.Panel))

    private fun setStack(value: List<Screen>) {
        _stack.value = if (value.isEmpty()) listOf(Screen.Connect) else value
    }

    fun selectPreset(presetId: String) {
        val hostId = activeHostId.value ?: return
        _activePresetId.value = presetId
        viewModelScope.launch { settings.setActivePreset(hostId, presetId) }
    }

    fun reconnect() = repository.reconnectNow()

    fun clearNotice() {
        _notice.value = null
    }

    fun showNotice(text: String) {
        _notice.value = text
    }

    fun setCompareWindow(millis: Long) {
        _compareWindowMs.value = millis
    }

    /** Сравнение больше не привязано к пресету: любые три датчика на выбор. */
    fun toggleCompareSensor(sensorId: String) {
        val current = _compareSensors.value
        _compareSensors.value = when {
            current.contains(sensorId) -> current - sensorId
            current.size >= 3 -> current.drop(1) + sensorId
            else -> current + sensorId
        }
    }

    fun inviteCommand(invite: Invite) {
        viewModelScope.launch {
            _pairState.value = PairUiState.Working
            _pairState.value = when (val outcome = repository.pair(invite, clientName())) {
                is PairOutcome.Paired -> {
                    setStack(listOf(Screen.Panel))
                    PairUiState.Idle
                }

                is PairOutcome.Pending -> {
                    setStack(listOf(Screen.Connect))
                    PairUiState.Message("ПК не подтвердил сопряжение. Проверьте приглашение и повторите.")
                }

                is PairOutcome.InvalidInvite -> PairUiState.Message("Приглашение недействительно или истекло. Создайте новое на ПК.")
                is PairOutcome.CodeConflict -> PairUiState.Message("Код уже использован. Создайте новое приглашение на ПК.")
                is PairOutcome.RateLimited -> PairUiState.Message("ПК отклонил подключение: превышен лимит телефонов.")
                is PairOutcome.TrustMismatch -> PairUiState.Message("Не удалось подтвердить ПК: сертификат не совпал с отпечатком.")
                is PairOutcome.Unreachable -> PairUiState.Message("ПК недоступен по указанному адресу. Проверьте сеть и адрес.")
            }
        }
    }

    fun manualEntry(fields: dev.hardwaredisplay.protocol.ManualEntryFields) {
        when (val parsed = dev.hardwaredisplay.protocol.parseManualEntry(fields)) {
            is InviteParse.Valid -> inviteCommand(parsed.invite)
            is InviteParse.Invalid -> _pairState.value = PairUiState.Message(manualReason(parsed.reason))
        }
    }

    fun manualJson(raw: String) {
        when (val parsed = dev.hardwaredisplay.protocol.parseInvite(raw)) {
            is InviteParse.Valid -> inviteCommand(parsed.invite)
            is InviteParse.Invalid -> _pairState.value = PairUiState.Message(manualReason(parsed.reason))
        }
    }

    fun resetPairState() {
        _pairState.value = PairUiState.Idle
    }

    fun selectHost(hostId: String) {
        viewModelScope.launch {
            repository.selectHost(hostId)
            setStack(listOf(Screen.Panel))
        }
    }

    fun confirmPending(hostId: String) {
        viewModelScope.launch {
            _pairState.value = PairUiState.Working
            when (val outcome = repository.confirmPending(hostId)) {
                is PairOutcome.Paired -> {
                    setStack(listOf(Screen.Panel))
                    _pairState.value = PairUiState.Idle
                }

                is PairOutcome.Unreachable -> _pairState.value = PairUiState.Message("ПК пока недоступен. Повторите позже.")
                else -> _pairState.value = PairUiState.Message("Сопряжение не подтверждено. Получите новое приглашение на ПК.")
            }
        }
    }

    fun renameHost(hostId: String, label: String) {
        viewModelScope.launch { repository.renameHost(hostId, label) }
    }

    fun removeHost(hostId: String) {
        viewModelScope.launch {
            repository.removeHost(hostId)
            if (settings.activeHostId.first() == null) {
                setStack(listOf(Screen.Connect))
            }
        }
    }

    // —— Редактор пресета ————————————————————————————————————————————————

    fun startEdit(preset: PresetEntity?, focusCardId: String? = null) {
        viewModelScope.launch {
            val cards = if (preset == null) emptyList() else database.presets().cards(preset.presetId)
            _draft.value = PresetDraft(
                presetId = preset?.presetId,
                name = preset?.name ?: "Новый пресет",
                theme = preset?.themeKind ?: ThemeKind.DARK,
                accent = preset?.accent ?: DEFAULT_ACCENT,
                fontScale = preset?.fontScale ?: 1f,
                roomy = preset?.roomy ?: false,
                cards = cards.map { it.toDraft() },
            )
            _editorFocus.value = focusCardId
        }
    }

    fun clearEditorFocus() {
        _editorFocus.value = null
    }

    fun exportPreset(preset: PresetEntity, onReady: (String, String) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val json = encodePreset(preset, database.presets().cards(preset.presetId))
            launch(Dispatchers.Main) { onReady(json, preset.name) }
        }
    }

    fun startNewPreset() = startEdit(null)

    fun draftRename(name: String) = updateDraft { it.copy(name = name) }

    fun draftSetTheme(theme: ThemeKind) = updateDraft { it.copy(theme = theme) }

    fun draftSetAccent(accent: String) = updateDraft { it.copy(accent = accent) }

    fun draftSetFontScale(scale: Float) = updateDraft { it.copy(fontScale = scale.coerceIn(0.8f, 1.35f)) }

    fun draftSetRoomy(roomy: Boolean) = updateDraft { it.copy(roomy = roomy) }

    fun draftMove(cardId: String, delta: Int) = updateDraft { current ->
        val index = current.cards.indexOfFirst { it.cardId == cardId }
        if (index < 0) return@updateDraft current
        val target = index + delta
        if (target !in current.cards.indices) return@updateDraft current
        val list = current.cards.toMutableList()
        val item = list.removeAt(index)
        list.add(target, item)
        current.copy(cards = list)
    }

    fun draftAddSensor(sensor: SensorDto, widget: WidgetKind = WidgetKind.NUMBER) = updateDraft { current ->
        if (current.cards.any { it.sensorId == sensor.sensorId }) {
            return@updateDraft current
        }
        val kind = catalog.value?.devices?.get(sensor.deviceId)?.kind.orEmpty()
        current.copy(
            cards = current.cards + CardDraft(
                cardId = UUID.randomUUID().toString(),
                sensorId = sensor.sensorId,
                deviceKind = kind,
                metricKey = sensor.metricKey,
                widget = widget,
                span = if (current.cards.isEmpty()) GRID_COLUMNS else 2,
                tall = current.cards.isEmpty(),
            )
        )
    }

    fun draftUpdateCard(cardId: String, transform: (CardDraft) -> CardDraft) = updateDraft { current ->
        current.copy(cards = current.cards.map { if (it.cardId == cardId) transform(it) else it })
    }

    fun draftRemove(cardId: String) = updateDraft { current ->
        current.copy(cards = current.cards.filterNot { it.cardId == cardId })
    }

    fun discardDraft() {
        _draft.value = null
    }

    fun saveDraft(copy: Boolean = false) {
        val current = _draft.value ?: return
        val hostId = activeHostId.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val presetId = current.presetId
            val targetId: String
            when {
                presetId == null || copy -> {
                    targetId = UUID.randomUUID().toString()
                    val position = database.presets().presets(hostId).size
                    database.presets().insertPreset(
                        PresetEntity(
                            presetId = targetId,
                            hostId = hostId,
                            name = if (copy) current.name + " (копия)" else current.name,
                            position = position,
                            theme = current.theme.name,
                            accent = current.accent,
                            fontScale = current.fontScale,
                            roomy = current.roomy,
                        )
                    )
                    database.presets().insertCards(current.cards.mapIndexed { index, card -> card.toEntity(targetId, index, hostId) })
                }

                else -> {
                    targetId = presetId
                    database.presets().rename(presetId, current.name)
                    database.presets().updateStyle(presetId, current.theme.name, current.accent, current.fontScale, current.roomy)
                    database.presets().replaceCards(presetId, current.cards.mapIndexed { index, card -> card.toEntity(presetId, index, hostId) })
                }
            }

            repository.refreshTrackedSensors()
            _activePresetId.value = targetId
            settings.setActivePreset(hostId, targetId)
            _draft.value = null
            _stack.value = listOf(Screen.Panel)
            _notice.value = "Пресет сохранён"
        }
    }

    fun duplicatePreset(preset: PresetEntity) {
        val hostId = activeHostId.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val cards = database.presets().cards(preset.presetId)
            val newId = UUID.randomUUID().toString()
            database.presets().insertPreset(
                preset.copy(
                    presetId = newId,
                    name = preset.name + " (копия)",
                    position = database.presets().presets(hostId).size,
                )
            )
            database.presets().insertCards(
                cards.mapIndexed { index, card -> card.copy(cardId = UUID.randomUUID().toString(), presetId = newId, position = index) }
            )
            repository.refreshTrackedSensors()
            _activePresetId.value = newId
            settings.setActivePreset(hostId, newId)
            _notice.value = "Пресет скопирован"
        }
    }

    fun deletePreset(preset: PresetEntity) {
        val hostId = activeHostId.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            database.presets().deletePreset(preset.presetId)
            repository.refreshTrackedSensors()
            val remaining = database.presets().presets(hostId)
            val next = remaining.firstOrNull()
            _activePresetId.value = next?.presetId
            if (next != null) {
                settings.setActivePreset(hostId, next.presetId)
            }
            if (_stack.value.lastOrNull() == Screen.Editor) {
                _draft.value = null
                setStack(listOf(Screen.Panel))
            }
        }
    }

    suspend fun presetJson(presetId: String): String? {
        val preset = database.presets().preset(presetId) ?: return null
        val cards = database.presets().cards(presetId)
        return encodePreset(preset, cards)
    }

    fun importPreset(json: String) {
        val hostId = activeHostId.value
        when (val parsed = decodePreset(json, catalog.value)) {
            is PresetImport.Failed -> _notice.value = importReason(parsed.reason)
            is PresetImport.Ok -> {
                if (hostId == null) {
                    _notice.value = "Сначала подключите ПК"
                    return
                }
                viewModelScope.launch(Dispatchers.IO) {
                    val newId = UUID.randomUUID().toString()
                    database.presets().insertPreset(
                        PresetEntity(
                            presetId = newId,
                            hostId = hostId,
                            name = parsed.preset.name,
                            position = database.presets().presets(hostId).size,
                            theme = ThemeKind.parse(parsed.preset.theme).name,
                            accent = parsed.preset.accent,
                            fontScale = parsed.preset.fontScale.coerceIn(0.8f, 1.35f),
                            roomy = parsed.preset.roomy,
                        )
                    )
                    val cards = parsed.cards.mapIndexed { index, card ->
                        CardEntity(
                            cardId = UUID.randomUUID().toString(),
                            presetId = newId,
                            position = index,
                            hostId = hostId,
                            sensorId = card.sensorId,
                            deviceKind = card.deviceKind,
                            metricKey = card.metricKey,
                            widget = card.widget.name,
                            span = card.span,
                            tall = card.tall,
                            accent = card.accent,
                            label = card.label,
                            decimals = card.decimals,
                            unit = card.unit,
                        )
                    }
                    database.presets().insertCards(cards)
                    repository.refreshTrackedSensors()
                    _activePresetId.value = newId
                    settings.setActivePreset(hostId, newId)
                    _stack.value = listOf(Screen.Panel)
                    _notice.value = if (parsed.unresolved > 0) {
                        "Импортирован пресет «${parsed.preset.name}», ${parsed.unresolved} датчик(а) не найдено"
                    } else {
                        "Импортирован пресет «${parsed.preset.name}»"
                    }
                }
            }
        }
    }

    suspend fun historyFor(sensorId: String, windowMs: Long): List<HistoryPointEntity> {
        val hostId = activeHostId.value ?: return emptyList()
        return database.history().range(hostId, sensorId, System.currentTimeMillis() - windowMs)
    }

    fun sensorsForSelection(): List<SensorDto> {
        val model = catalog.value ?: return emptyList()
        return model.sensors.values.sortedWith(compareBy({ it.deviceId }, { it.metricKey }))
    }

    fun sensor(sensorId: String): SensorDto? = catalog.value?.sensors?.get(sensorId)

    private fun updateDraft(transform: (PresetDraft) -> PresetDraft) {
        val current = _draft.value ?: return
        _draft.value = transform(current)
    }

    private fun CardEntity.toDraft() = CardDraft(
        cardId = cardId,
        sensorId = sensorId,
        deviceKind = deviceKind,
        metricKey = metricKey,
        widget = widgetKind,
        span = span.coerceIn(1, GRID_COLUMNS),
        tall = tall,
        accent = accent,
        label = label,
        decimals = decimals,
        unit = unit,
    )

    private fun CardDraft.toEntity(presetId: String, position: Int, hostId: String) = CardEntity(
        cardId = if (cardId.isEmpty()) UUID.randomUUID().toString() else cardId,
        presetId = presetId,
        position = position,
        hostId = hostId,
        sensorId = sensorId,
        deviceKind = deviceKind,
        metricKey = metricKey,
        widget = widget.name,
        span = span.coerceIn(1, GRID_COLUMNS),
        tall = tall,
        accent = accent,
        label = label,
        decimals = decimals,
        unit = unit,
    )

    private fun manualReason(reason: String): String = when (reason) {
        "too_large" -> "Слишком длинные данные приглашения."
        "bad_json" -> "Не удалось разобрать данные приглашения."
        "unsupported_version" -> "Версия приглашения не поддерживается приложением."
        "bad_host_id" -> "Неверное имя ПК или идентификатор."
        "bad_ip" -> "Адрес должен быть локальным IPv4, например 192.168.1.20."
        "bad_port" -> "Порт должен быть числом от 1 до 65535."
        "bad_fingerprint" -> "Отпечаток сертификата должен содержать 64 шестнадцатеричных символа."
        "bad_code" -> "Код приглашения должен содержать 32 шестнадцатеричных символа."
        else -> "Проверьте данные приглашения."
    }

    private fun importReason(reason: String): String = when (reason) {
        "bad_json" -> "Файл не похож на пресет HardwareDisplay."
        "unsupported_version" -> "Пресет создан более новой версией приложения."
        "no_cards" -> "В пресете нет карточек."
        "no_sensors" -> "Ни один датчик из пресета не найден на этом ПК."
        "empty_name" -> "У пресета нет названия."
        else -> "Не удалось прочитать пресет."
    }

    private fun clientName(): String = "Android " + android.os.Build.MODEL

    companion object {
        const val MAX_COMPARE = 3
    }
}
