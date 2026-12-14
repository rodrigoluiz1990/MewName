package com.mewname.app

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter

internal enum class FeedbackNoteKind(val folder: String) { ERROR("erro"), IMPROVEMENT("melhoria") }

/** The last read the trainer can attach: the exported log text and the captured screen. */
internal class FeedbackNoteAttachment(val readLog: String, val screenshot: Bitmap?)

/**
 * Notes for the next development session, kept where `adb pull` reaches them without run-as:
 * Android/data/com.mewname.app/files/feedback/<date>_<kind>/. Imported notes are moved to
 * feedback/processadas by the developer tooling, so only the pending folders count toward the limit.
 */
internal object FeedbackNoteStore {
    const val DIR = "feedback"
    const val PROCESSED_DIR = "processadas"
    const val MAX_PENDING = 50
    private val folderTime = DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss")

    fun root(context: Context): File = File(context.getExternalFilesDir(null) ?: context.filesDir, DIR)

    fun save(
        context: Context,
        kind: FeedbackNoteKind,
        text: String,
        origin: String,
        attachment: FeedbackNoteAttachment?,
        now: OffsetDateTime = OffsetDateTime.now()
    ): File {
        val note = text.trim()
        require(note.isNotEmpty()) { "Empty feedback note" }
        val root = root(context)
        val base = "${now.format(folderTime)}_${kind.folder}"
        val folder = generateSequence(1) { it + 1 }.map { if (it == 1) base else "${base}_$it" }
            .map { File(root, it) }.first { !it.exists() }
        check(folder.mkdirs()) { "Could not create ${folder.path}" }
        val attachments = mutableListOf<String>()
        attachment?.readLog?.takeIf { it.isNotBlank() }?.let {
            File(folder, "leitura.txt").writeText(it, Charsets.UTF_8)
            attachments += "leitura.txt"
        }
        attachment?.screenshot?.takeIf { !it.isRecycled }?.let { bitmap ->
            File(folder, "captura.jpg").outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            attachments += "captura.jpg"
        }
        val json = JSONObject()
            .put("tipo", kind.folder)
            .put("texto", note)
            .put("criada_em", now.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME))
            .put("origem", origin)
            .put("app_versao", BuildConfig.VERSION_NAME)
            .put("app_version_code", BuildConfig.VERSION_CODE)
            .put("aparelho", "${Build.MANUFACTURER} ${Build.MODEL}".trim())
            .put("android_sdk", Build.VERSION.SDK_INT)
            .put("idioma", savedAppLanguage(context).name)
            .put("anexos", JSONArray(attachments))
        // Written last: a folder with nota.json is a complete note.
        File(folder, "nota.json").writeText(json.toString(2), Charsets.UTF_8)
        prune(root)
        return folder
    }

    fun pendingNotes(context: Context): List<File> = pending(root(context))

    private fun pending(root: File): List<File> = root.listFiles().orEmpty()
        .filter { it.isDirectory && it.name != PROCESSED_DIR }
        .sortedBy { it.name }

    // Screenshots are large; keep the newest notes the developer has not imported yet.
    private fun prune(root: File) {
        val notes = pending(root)
        notes.take((notes.size - MAX_PENDING).coerceAtLeast(0)).forEach { it.deleteRecursively() }
    }
}

@Composable
internal fun FeedbackNotePanel(
    attachmentAvailable: Boolean,
    onClose: () -> Unit,
    onSave: (FeedbackNoteKind, String, Boolean) -> Unit
) {
    val language = appLanguage()
    var kind by remember { mutableStateOf(FeedbackNoteKind.ERROR) }
    var text by remember { mutableStateOf("") }
    var attach by remember { mutableStateOf(attachmentAvailable) }
    AppModalPanel(
        title = lt(language, "Registrar nota", "Record note", "Registrar nota"),
        onClose = onClose,
        actions = {
            AppActionButton(onClick = { onSave(kind, text.trim(), attach && attachmentAvailable) },
                enabled = text.isNotBlank()) {
                Text(lt(language, "Salvar", "Save", "Guardar"))
            }
        }
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            AppPillTabRow(selectedTabIndex = kind.ordinal) {
                AppPillTab(kind == FeedbackNoteKind.ERROR, { kind = FeedbackNoteKind.ERROR }) {
                    Text(lt(language, "Erro", "Bug", "Error"))
                }
                AppPillTab(kind == FeedbackNoteKind.IMPROVEMENT, { kind = FeedbackNoteKind.IMPROVEMENT }) {
                    Text(lt(language, "Melhoria", "Improvement", "Mejora"))
                }
            }
        }
        AppGlassTextField(value = text, onValueChange = { text = it },
            modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
            label = { Text(lt(language, "O que aconteceu ou o que melhorar?", "What happened or what to improve?",
                "¿Qué pasó o qué mejorar?")) })
        if (attachmentAvailable) {
            AppToggleRow(
                label = lt(language, "Anexar última leitura", "Attach last read", "Adjuntar última lectura"),
                description = lt(language, "Inclui o print, o texto do OCR e os dados reconhecidos.",
                    "Includes the screenshot, OCR text and recognized data.",
                    "Incluye la captura, el texto del OCR y los datos reconocidos."),
                checked = attach,
                onCheckedChange = { attach = it }
            )
        }
        Text(lt(language, "A nota fica salva no aparelho para a próxima sessão de desenvolvimento.",
            "The note stays on this device for the next development session.",
            "La nota queda guardada en el dispositivo para la próxima sesión de desarrollo."))
    }
}
