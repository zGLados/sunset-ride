package io.github.zglados.sunsetride

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException

@RunWith(AndroidJUnit4::class)
class ProfilePictureTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test
    fun savesTheMiddleAndCanBeRemoved(): Unit = runBlocking {
        ProfilePicture.remove(context)
        assertNull(ProfilePicture.load(context))
        for ((width, height) in listOf(3000 to 1000, 1000 to 3000, 40 to 30)) {
            // A green square in the middle of a red picture
            val image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val side = minOf(width, height)
            val left = (width - side) / 2f
            val top = (height - side) / 2f
            Canvas(image).apply {
                drawColor(Color.RED)
                drawRect(left, top, left + side, top + side, Paint().apply { color = Color.GREEN })
            }
            val file = File(context.cacheDir, "test.png")
            file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
            ProfilePicture.save(context, Uri.fromFile(file))
            val saved = ProfilePicture.load(context)!!
            assertEquals(384, saved.width)
            assertEquals(384, saved.height)
            for (x in listOf(20, 192, 363)) for (y in listOf(20, 192, 363)) {
                val pixel = saved.getPixel(x, y)
                assertTrue("$width x $height at $x, $y", Color.green(pixel) > 200 && Color.red(pixel) < 60)
            }
        }
        // Something that is no picture keeps the old one
        val text = File(context.cacheDir, "test.txt").apply { writeText("no picture") }
        assertThrows(IOException::class.java) { runBlocking { ProfilePicture.save(context, Uri.fromFile(text)) } }
        assertNotNull(ProfilePicture.load(context))
        ActivityScenario.launch(MainActivity::class.java).use {
            Thread.sleep(4000)
            instrumentation.uiAutomation.executeShellCommand("screencap -p /sdcard/Download/app-picture.png").close()
            Thread.sleep(1500)
        }
        ProfilePicture.remove(context)
        assertNull(ProfilePicture.load(context))
    }
}
