package dev.hardwaredisplay.data

import dev.hardwaredisplay.protocol.CatalogFrame
import dev.hardwaredisplay.protocol.DeviceDto
import dev.hardwaredisplay.protocol.SensorDto
import dev.hardwaredisplay.session.CatalogModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PresetJsonTest {

    private val catalog = CatalogModel.from(
        CatalogFrame(
            v = 1,
            type = "catalog",
            revision = 1,
            devices = listOf(DeviceDto("cpu-01", "cpu", "Процессор")),
            sensors = listOf(
                SensorDto("cpu-01-time", "cpu-01", "cpu.time_busy.percent", "Загрузка CPU", "percent", "test", 1000),
                SensorDto("cpu-01-temp", "cpu-01", "cpu.temperature.package", "Температура CPU", "celsius", "test", 1000),
            ),
        )
    )

    private val preset = PresetEntity(
        presetId = "p1",
        hostId = "host",
        name = "Мой пресет",
        position = 0,
        theme = ThemeKind.AMOLED.name,
        accent = "#71D6E7",
        fontScale = 1.1f,
        roomy = true,
    )

    private val cards = listOf(
        CardEntity(
            cardId = "c1",
            presetId = "p1",
            position = 0,
            hostId = "host",
            sensorId = "cpu-01-time",
            deviceKind = "cpu",
            metricKey = "cpu.time_busy.percent",
            widget = WidgetKind.GAUGE.name,
            span = 4,
            tall = true,
            accent = "#FFCF79",
            label = "Процессор",
            decimals = 0,
            unit = "%",
        ),
        CardEntity(
            cardId = "c2",
            presetId = "p1",
            position = 1,
            hostId = "host",
            sensorId = "cpu-01-temp",
            deviceKind = "cpu",
            metricKey = "cpu.temperature.package",
            widget = WidgetKind.SPARK.name,
            span = 2,
        ),
    )

    @Test
    fun roundTripKeepsLayoutAndStyle() {
        val json = encodePreset(preset, cards)
        val parsed = decodePreset(json, catalog)

        assertTrue(parsed is PresetImport.Ok)
        val result = parsed as PresetImport.Ok

        assertEquals("Мой пресет", result.preset.name)
        assertEquals("AMOLED", result.preset.theme)
        assertEquals(2, result.cards.size)
        assertEquals(WidgetKind.GAUGE, result.cards[0].widget)
        assertEquals(4, result.cards[0].span)
        assertEquals("Процессор", result.cards[0].label)
        assertEquals(0, result.cards[0].decimals)
        assertEquals(0, result.unresolved)
    }

    @Test
    fun bindsByMetricKeyWhenSensorIdDiffers() {
        val json = encodePreset(preset, cards)
            .replace("cpu-01-time", "another-pc-sensor")
            .replace("cpu-01-temp", "another-temp")

        val parsed = decodePreset(json, catalog) as PresetImport.Ok

        assertEquals("cpu-01-time", parsed.cards[0].sensorId)
        assertEquals("cpu-01-temp", parsed.cards[1].sensorId)
    }

    @Test
    fun rejectsPresetThatHasNoSensorsOnThisPc() {
        val foreign = CardEntity(
            cardId = "c3",
            presetId = "p1",
            position = 0,
            hostId = "host",
            sensorId = "gpu-01-busy",
            deviceKind = "gpu",
            metricKey = "gpu.utilization.percent",
            widget = WidgetKind.NUMBER.name,
            span = 2,
        )

        val parsed = decodePreset(encodePreset(preset, listOf(foreign)), catalog)

        assertTrue(parsed is PresetImport.Failed)
        assertEquals("no_sensors", (parsed as PresetImport.Failed).reason)
    }

    @Test
    fun rejectsBrokenAndEmptyPresets() {
        assertTrue(decodePreset("не json", catalog) is PresetImport.Failed)
        assertTrue(decodePreset("""{"format":1,"name":"x","cards":[]}""", catalog) is PresetImport.Failed)
        assertTrue(decodePreset("""{"format":99,"name":"x","cards":[]}""", catalog) is PresetImport.Failed)
    }
}
