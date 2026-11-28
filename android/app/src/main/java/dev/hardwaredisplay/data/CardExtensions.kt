package dev.hardwaredisplay.data

import androidx.compose.ui.graphics.Color

val CardEntity.widgetKind: WidgetKind
    get() = WidgetKind.parse(widget)

val PresetEntity.themeKind: ThemeKind
    get() = ThemeKind.parse(theme)

/** Цвет акцента карточки: собственный или из оформления пресета. */
fun CardEntity.accentColor(preset: PresetEntity?): Color =
    parseAccent(accent ?: preset?.accent) ?: Color(0xFFD4F86E)

fun parseAccent(raw: String?): Color? {
    val text = raw?.trim().orEmpty()
    if (text.length != 7 || !text.startsWith("#")) return null
    val value = text.drop(1).toLongOrNull(16) ?: return null
    return Color(0xFF000000L or value)
}

fun formatAccent(color: Color): String =
    String.format("#%02X%02X%02X", (color.red * 255).toInt(), (color.green * 255).toInt(), (color.blue * 255).toInt())
