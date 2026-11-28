package dev.hardwaredisplay.session

import dev.hardwaredisplay.data.DEFAULT_ACCENT
import dev.hardwaredisplay.data.GRID_COLUMNS
import dev.hardwaredisplay.data.WidgetKind
import dev.hardwaredisplay.protocol.DeviceKind
import dev.hardwaredisplay.protocol.SensorDto
import dev.hardwaredisplay.protocol.SensorUnit

data class CardSpec(
    val sensorId: String,
    val widget: WidgetKind,
    val span: Int,
    val tall: Boolean = false,
)

data class PresetSpec(
    val name: String,
    val accent: String,
    val cards: List<CardSpec>,
)

/**
 * Стартовые пресеты строятся из фактического каталога: карточки создаются только для
 * существующих датчиков, поэтому отсутствие GPU или температур не даёт ложных нулей.
 */
fun buildDefaultPresets(catalog: CatalogModel): List<PresetSpec> {
    val sensors = catalog.sensors.values.sortedWith(compareBy({ it.deviceId }, { it.sensorId }))
    if (sensors.isEmpty()) {
        return emptyList()
    }

    fun kindOf(sensor: SensorDto): String? = catalog.devices[sensor.deviceId]?.kind

    fun find(key: String, kind: String? = null): SensorDto? = sensors.firstOrNull {
        it.metricKey == key && (kind == null || kindOf(it) == kind)
    }

    val cpu = sensors.filter { kindOf(it) == DeviceKind.CPU }
    val gpu = sensors.filter { kindOf(it) == DeviceKind.GPU }
    val memory = sensors.filter { kindOf(it) == DeviceKind.MEMORY }
    val storage = sensors.filter { kindOf(it) == DeviceKind.STORAGE }
    val temperatures = sensors.filter { it.unit == SensorUnit.CELSIUS }

    val presets = mutableListOf<PresetSpec>()

    // «Обзор»: четыре крупных показателя и мелочь под ними.
    run {
        val cards = mutableListOf<CardSpec>()
        find("cpu.time_busy.percent")?.let { cards += CardSpec(it.sensorId, WidgetKind.GAUGE, 2, tall = true) }
        memory.firstOrNull { it.unit == SensorUnit.PERCENT }
            ?.let { cards += CardSpec(it.sensorId, WidgetKind.BAR, 2, tall = true) }
        find("gpu.utilization.percent")?.let { cards += CardSpec(it.sensorId, WidgetKind.GAUGE, 2, tall = true) }
        find("gpu.memory.used.percent")?.let { cards += CardSpec(it.sensorId, WidgetKind.BAR, 2, tall = true) }

        val extras = buildList {
            gpu.firstOrNull { it.metricKey.startsWith("gpu.temperature") }?.let { add(it) }
            cpu.firstOrNull { it.metricKey.startsWith("cpu.temperature") }?.let { add(it) }
            storage.firstOrNull { it.metricKey == "disk.read.bytes_per_second" }?.let { add(it) }
            storage.firstOrNull { it.metricKey == "disk.write.bytes_per_second" }?.let { add(it) }
        }
        extras.take(4).forEach { cards += CardSpec(it.sensorId, WidgetKind.NUMBER, 2) }

        if (cards.isEmpty()) {
            cards += CardSpec(sensors.first().sensorId, WidgetKind.NUMBER, 4, tall = true)
        }

        presets += PresetSpec("Обзор", DEFAULT_ACCENT, cards)
    }

    // «Игры»: график GPU и температуры, чтобы видеть троттлинг.
    if (gpu.isNotEmpty() || temperatures.isNotEmpty()) {
        val cards = mutableListOf<CardSpec>()
        find("gpu.utilization.percent")
            ?.let { cards += CardSpec(it.sensorId, WidgetKind.CHART, GRID_COLUMNS, tall = true) }
        gpu.firstOrNull { it.metricKey.contains("hotspot") }
            ?.let { cards += CardSpec(it.sensorId, WidgetKind.NUMBER, 2) }
        gpu.firstOrNull { it.metricKey.startsWith("gpu.temperature") }
            ?.let { cards += CardSpec(it.sensorId, WidgetKind.NUMBER, 2) }
        find("cpu.time_busy.percent")?.let { cards += CardSpec(it.sensorId, WidgetKind.SPARK, 4) }
        gpu.firstOrNull { it.metricKey.startsWith("gpu.fan") }
            ?.let { cards += CardSpec(it.sensorId, WidgetKind.NUMBER, 2) }
        gpu.firstOrNull { it.metricKey == "gpu.memory.used.percent" }
            ?.let { cards += CardSpec(it.sensorId, WidgetKind.BAR, 2) }

        if (cards.size >= 2) {
            presets += PresetSpec("Игры", "#71D6E7", cards)
        }
    }

    // «Температуры»: все температурные датчики компактными карточками.
    if (temperatures.size >= 2) {
        presets += PresetSpec(
            "Температуры",
            "#FFCF79",
            temperatures.take(12).map { CardSpec(it.sensorId, WidgetKind.NUMBER, 2) },
        )
    }

    // «Диски»: активность и скорость каждого накопителя.
    if (storage.isNotEmpty()) {
        val cards = mutableListOf<CardSpec>()
        storage.firstOrNull { it.metricKey == "disk.busy.percent" }
            ?.let { cards += CardSpec(it.sensorId, WidgetKind.BAR, GRID_COLUMNS, tall = true) }
        storage.filter { it.metricKey == "disk.read.bytes_per_second" }
            .take(4)
            .forEach { cards += CardSpec(it.sensorId, WidgetKind.SPARK, 2) }
        storage.filter { it.metricKey == "disk.write.bytes_per_second" }
            .take(4)
            .forEach { cards += CardSpec(it.sensorId, WidgetKind.SPARK, 2) }

        if (cards.size >= 2) {
            presets += PresetSpec("Диски", "#C2A7FF", cards)
        }
    }

    // «Память»: процент использования первым, затем занято и всего.
    if (memory.isNotEmpty()) {
        val ordered = listOfNotNull(
            memory.firstOrNull { it.metricKey == "memory.used.percent" },
            memory.firstOrNull { it.metricKey == "memory.used.bytes" },
            memory.firstOrNull { it.metricKey == "memory.total.bytes" },
        ).ifEmpty { memory.take(3) }

        presets += PresetSpec(
            "Память",
            "#8FE388",
            ordered.map { CardSpec(it.sensorId, WidgetKind.NUMBER, 2, tall = true) },
        )
    }

    return presets
}
