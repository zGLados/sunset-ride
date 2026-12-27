package io.github.zglados.sunsetride

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.zip.ZipInputStream

/** Builds the ZIP and reads it the way another app does. */
@RunWith(AndroidJUnit4::class)
class ShareTestDataTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun shared(app: AppData, tracks: Boolean): Map<String, String> = runBlocking {
        val chooser = shareTestData(context, app, tracks)
        val send = IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java)!!
        val uri = IntentCompat.getParcelableExtra(send, Intent.EXTRA_STREAM, Uri::class.java)!!
        assertEquals("application/zip", context.contentResolver.getType(uri))
        val files = mutableMapOf<String, String>()
        ZipInputStream(context.contentResolver.openInputStream(uri)!!).use { zip ->
            generateSequence { zip.nextEntry }.forEach { files[it.name] = zip.readBytes().decodeToString() }
        }
        files
    }

    @Test
    fun positionsOnlyIfWanted() = runBlocking {
        val dao = RideDatabase.get(context).recordings()
        val recording = Recording(startMillis = 1_700_000_000_000, endMillis = 1_700_000_600_000, movingMillis = 600_000, meters = 3000.0)
        val id = dao.add(recording)
        dao.addPoints(listOf(TrackPoint(id, 0, GpsPoint(1_700_000_000_000, 25.77123, -80.19456, 5f, 10.0, 5f))))
        try {
            val app = AppData(false, emptySet(), emptyList(), emptyList(), emptyList(), null, listOf(recording.copy(id = id)), null)
            val without = shared(app, false)
            assertFalse("tracks.csv" in without)
            assertTrue(without.values.none { "25.77123" in it })
            assertTrue(without.getValue("info.txt").contains("Goals: "))
            assertTrue(without.getValue("log.txt").contains("Process started"))
            assertTrue(shared(app, true).getValue("tracks.csv").contains("25.77123,-80.19456"))
        } finally {
            dao.delete(id)
        }
    }
}
