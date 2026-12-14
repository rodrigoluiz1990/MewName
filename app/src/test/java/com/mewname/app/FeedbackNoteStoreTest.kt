package com.mewname.app

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.OffsetDateTime
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
class FeedbackNoteStoreTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val now = OffsetDateTime.of(2026, 12, 14, 15, 30, 5, 0, ZoneOffset.ofHours(-3))

    @After fun clean() { FeedbackNoteStore.root(context).deleteRecursively() }

    @Test fun noteWithAttachmentWritesJsonLogAndScreenshot() {
        val screen = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        val folder = FeedbackNoteStore.save(context, FeedbackNoteKind.ERROR, "  Heatran virou Dialga  ", "sobreposicao",
            FeedbackNoteAttachment("Chefe: Heatran", screen), now)
        assertEquals("2026-12-14_153005_erro", folder.name)
        assertEquals(File(context.getExternalFilesDir(null), "feedback"), folder.parentFile)
        val json = JSONObject(File(folder, "nota.json").readText())
        assertEquals("erro", json.getString("tipo"))
        assertEquals("Heatran virou Dialga", json.getString("texto"))
        assertEquals("2026-12-14T15:30:05-03:00", json.getString("criada_em"))
        assertEquals("sobreposicao", json.getString("origem"))
        assertEquals(BuildConfig.VERSION_CODE, json.getInt("app_version_code"))
        assertEquals(listOf("leitura.txt", "captura.jpg"), (0 until json.getJSONArray("anexos").length()).map { json.getJSONArray("anexos").getString(it) })
        assertEquals("Chefe: Heatran", File(folder, "leitura.txt").readText())
        assertTrue(File(folder, "captura.jpg").length() > 0)
    }

    @Test fun textOnlyNoteHasNoAttachmentsAndSameSecondNotesDoNotCollide() {
        val first = FeedbackNoteStore.save(context, FeedbackNoteKind.IMPROVEMENT, "Mostrar PC", "app", null, now)
        val second = FeedbackNoteStore.save(context, FeedbackNoteKind.IMPROVEMENT, "Outra ideia", "app", null, now)
        assertEquals("2026-12-14_153005_melhoria", first.name)
        assertEquals("2026-12-14_153005_melhoria_2", second.name)
        assertEquals(listOf("nota.json"), first.list()!!.toList())
        assertEquals(0, JSONObject(File(first, "nota.json").readText()).getJSONArray("anexos").length())
    }

    @Test fun blankNoteIsRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            FeedbackNoteStore.save(context, FeedbackNoteKind.ERROR, "   ", "app", null, now)
        }
    }

    @Test fun onlyPendingNotesCountTowardTheLimit() {
        val processed = File(FeedbackNoteStore.root(context), FeedbackNoteStore.PROCESSED_DIR).apply { mkdirs() }
        repeat(FeedbackNoteStore.MAX_PENDING + 2) { index ->
            FeedbackNoteStore.save(context, FeedbackNoteKind.ERROR, "nota $index", "app", null, now.plusMinutes(index.toLong()))
        }
        val pending = FeedbackNoteStore.pendingNotes(context)
        assertEquals(FeedbackNoteStore.MAX_PENDING, pending.size)
        assertEquals("nota 2", JSONObject(File(pending.first(), "nota.json").readText()).getString("texto"))
        assertTrue(processed.isDirectory)
    }
}
