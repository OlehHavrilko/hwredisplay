package dev.hardwaredisplay.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/** Обмен пресетами как обычными файлами: экспорт в «Поделиться», импорт через выбор файла. */
object PresetSharing {

    fun share(context: Context, json: String, name: String) {
        val directory = File(context.cacheDir, "presets").apply { mkdirs() }
        val file = File(directory, safeFileName(name) + ".hardwaredisplay.json")
        file.writeText(json)

        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        context.startActivity(Intent.createChooser(intent, "Поделиться пресетом"))
    }

    fun read(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            input.readBytes().toString(Charsets.UTF_8)
        }
    }.getOrNull()

    private fun safeFileName(name: String): String =
        name.trim().replace(Regex("[^\\p{L}\\p{N}._ -]"), "_").ifBlank { "preset" }
}
