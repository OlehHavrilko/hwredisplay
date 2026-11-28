package dev.hardwaredisplay.data

import dev.hardwaredisplay.protocol.ProtocolJson
import dev.hardwaredisplay.session.CatalogModel
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

/**
 * Пресет в переносимом JSON. Привязка идёт не только к sensorId, но и к metricKey:
 * так пресет, собранный на одном ПК, находит те же датчики на другом.
 */
@Serializable
data class PresetExport(
    val format: Int = PRESET_FORMAT,
    val name: String,
    val theme: String = ThemeKind.DARK.name,
    val accent: String = DEFAULT_ACCENT,
    val fontScale: Float = 1f,
    val roomy: Boolean = false,
    val cards: List<CardExport> = emptyList(),
)

@Serializable
data class CardExport(
    val sensorId: String? = null,
    val metricKey: String = "",
    val deviceKind: String = "",
    val widget: String = WidgetKind.NUMBER.name,
    val span: Int = 2,
    val tall: Boolean = false,
    val accent: String? = null,
    val label: String? = null,
    val decimals: Int? = null,
    val unit: String? = null,
)

const val PRESET_FORMAT = 1

data class ImportedCard(
    val sensorId: String,
    val deviceKind: String,
    val metricKey: String,
    val widget: WidgetKind,
    val span: Int,
    val tall: Boolean,
    val accent: String?,
    val label: String?,
    val decimals: Int?,
    val unit: String?,
)

sealed interface PresetImport {
    data class Ok(val preset: PresetExport, val cards: List<ImportedCard>, val unresolved: Int) : PresetImport
    data class Failed(val reason: String) : PresetImport
}

fun encodePreset(preset: PresetEntity, cards: List<CardEntity>): String =
    ProtocolJson.encodeToString(
        PresetExport(
            name = preset.name,
            theme = preset.theme,
            accent = preset.accent,
            fontScale = preset.fontScale,
            roomy = preset.roomy,
            cards = cards.map { card ->
                CardExport(
                    sensorId = card.sensorId,
                    metricKey = card.metricKey,
                    deviceKind = card.deviceKind,
                    widget = card.widget,
                    span = card.span,
                    tall = card.tall,
                    accent = card.accent,
                    label = card.label,
                    decimals = card.decimals,
                    unit = card.unit,
                )
            },
        )
    )

/**
 * Разбирает JSON и подбирает датчики по каталогу активного ПК. Нераспознанные карточки
 * пропускаются: импорт не создаёт карточки, которые заведомо не смогут показать значение.
 */
fun decodePreset(json: String, catalog: CatalogModel?): PresetImport {
    val preset = try {
        ProtocolJson.decodeFromString<PresetExport>(json)
    } catch (error: Exception) {
        return PresetImport.Failed("bad_json")
    }

    if (preset.name.isBlank()) {
        return PresetImport.Failed("empty_name")
    }

    if (preset.format > PRESET_FORMAT) {
        return PresetImport.Failed("unsupported_version")
    }

    if (preset.cards.isEmpty()) {
        return PresetImport.Failed("no_cards")
    }

    val sensors = catalog?.sensors?.values.orEmpty()
    var unresolved = 0
    val cards = preset.cards.mapNotNull { card ->
        val match = sensors.firstOrNull { it.sensorId == card.sensorId }
            ?: sensors.firstOrNull {
                it.metricKey == card.metricKey && (card.deviceKind.isEmpty() || it.deviceId.contains(card.deviceKind))
            }
            ?: sensors.firstOrNull { it.metricKey == card.metricKey }

        if (match == null) {
            unresolved++
            null
        } else {
            ImportedCard(
                sensorId = match.sensorId,
                deviceKind = catalog?.devices?.get(match.deviceId)?.kind.orEmpty(),
                metricKey = match.metricKey,
                widget = WidgetKind.parse(card.widget),
                span = card.span.coerceIn(1, GRID_COLUMNS),
                tall = card.tall,
                accent = card.accent?.takeIf { parseAccent(it) != null },
                label = card.label?.takeIf { it.isNotBlank() },
                decimals = card.decimals?.coerceIn(0, 3),
                unit = card.unit?.takeIf { it.isNotBlank() },
            )
        }
    }

    if (cards.isEmpty()) {
        return PresetImport.Failed("no_sensors")
    }

    return PresetImport.Ok(preset, cards, unresolved)
}
