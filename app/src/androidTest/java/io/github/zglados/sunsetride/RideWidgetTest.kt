package io.github.zglados.sunsetride

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.util.SizeF
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withTranslation
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Duration
import java.time.Instant

/** Draws the widget in every size and state, with a normal and a large font: no text may be cut off. */
@RunWith(AndroidJUnit4::class)
class RideWidgetTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val now = Instant.parse("2026-12-23T22:10:00Z") // with long names and times
    private fun ago(hours: Long) = now.minus(Duration.ofHours(hours))
    private val rides = WidgetRides(
        listOf(3L to 12.4, 60L to 26.8, 200L to 48.0, 370L to 55.0, 540L to 58.0, 700L to 66.0, 870L to 60.0, 1040L to 50.0, 1210L to 63.0)
            .map { (hours, km) -> ago(hours).epochSecond to km },
        (0L..21).map { ago(it * 84 + 3).epochSecond },
    )
    private val states = listOf(
        "rest" to Progress(60.0, ago(5)), "open" to Progress(60.0, ago(40)), "missed" to Progress(60.0, ago(90)),
        "none" to Progress(0.0, null), "paused" to Progress(60.0, ago(60)),
    ).map { (name, progress) ->
        val pauses = if (name == "paused") listOf(Pause(ago(9), null)) else emptyList()
        name to widgetState(progress, rides, now, Goals(km = 120), pauses)
    }
    // Four and five tiles across a phone, in dp
    private val spaces = listOf(74 to 84, 152 to 84, 230 to 84, 308 to 84, 152 to 172, 308 to 172, 308 to 260, 350 to 71, 257 to 71) +
        WidgetSize.entries.map { it.width to it.height }

    /** Waits for the end of the command. */
    private fun shell(command: String) =
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).use { it.readBytes() }

    private fun draw(context: Context, state: WidgetState, width: Int, height: Int): View {
        val density = context.resources.displayMetrics.density
        val frame = FrameLayout(context)
        val view = RideWidget.views(context, state, WidgetSize.of(width, height)).apply(context, frame)
        frame.addView(view, FrameLayout.LayoutParams(-1, -1))
        fun exactly(dp: Int) = View.MeasureSpec.makeMeasureSpec((dp * density).toInt(), View.MeasureSpec.EXACTLY)
        repeat(2) { // the text size is only known after the first layout
            frame.measure(exactly(width), exactly(height))
            frame.layout(0, 0, frame.measuredWidth, frame.measuredHeight)
        }
        return frame
    }

    private fun texts(view: View): List<TextView> = when (view) {
        is TextView -> listOf(view)
        is ViewGroup -> (0 until view.childCount).flatMap { texts(view.getChildAt(it)) }
        else -> emptyList()
    }

    /** Every visible view lies inside its parent. */
    private fun inside(view: View): Boolean = view !is ViewGroup || (0 until view.childCount).map(view::getChildAt).filter { it.visibility == View.VISIBLE }
        .all { it.top >= 0 && it.left >= 0 && it.bottom <= view.height && it.right <= view.width && inside(it) }

    private fun save(name: String, bitmap: Bitmap) {
        val file = File(instrumentation.targetContext.getExternalFilesDir(null), "app-$name.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        shell("cp ${file.path} /sdcard/Download/${file.name}")
    }

    @Test
    fun nothingIsCutOff() = instrumentation.targetContext.let { base ->
        for (font in listOf(1f, 1.3f, 2f)) {
            val context = base.createConfigurationContext(Configuration(base.resources.configuration).apply { fontScale = font })
            instrumentation.runOnMainSync {
                for ((name, state) in states) for ((width, height) in spaces) {
                    val view = draw(context, state, width, height)
                    val where = "$name, $width x $height, font $font"
                    assertTrue("Does not fit: $where", inside(view))
                    for (text in texts(view)) {
                        assertEquals("Cut off: ${text.text}, $where", 0, text.layout.getEllipsisCount(0))
                        assertTrue("Too small: ${text.text} ${text.textSize}, $where", text.textSize >= 9 * base.resources.displayMetrics.density)
                    }
                }
            }
        }
    }

    /** The sample in the launcher's widget list. */
    @Test
    fun previewIsFilled() {
        val context = instrumentation.targetContext
        val density = context.resources.displayMetrics.density
        val bitmap = createBitmap((257 * density).toInt(), (71 * density).toInt())
        instrumentation.runOnMainSync {
            val view = View.inflate(context, R.layout.widget_preview, null)
            fun exactly(size: Int) = View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY)
            view.measure(exactly(bitmap.width), exactly(bitmap.height))
            view.layout(0, 0, bitmap.width, bitmap.height)
            assertTrue(inside(view))
            assertEquals(listOf("Level 3/4", "Resting", "Opens Thu 17:10", "39 km"), texts(view).map { it.text.toString() })
            view.draw(Canvas(bitmap))
        }
        save("widget-preview", bitmap)
    }

    @Test
    fun picture() {
        val context = instrumentation.targetContext
        val density = context.resources.displayMetrics.density
        val places = listOf(0 to 0, 88 to 0, 0 to 98, 0 to 196, 252 to 0, 418 to 0, 418 to 186, 0 to 294, 0 to 379)
        for ((name, state) in states) {
            val bitmap = createBitmap((750 * density).toInt(), (470 * density).toInt())
            instrumentation.runOnMainSync {
                val canvas = Canvas(bitmap)
                canvas.drawColor(Color.DKGRAY)
                spaces.zip(places).forEach { (space, place) ->
                    canvas.withTranslation((12 + place.first) * density, (12 + place.second) * density) {
                        draw(context, state, space.first, space.second).draw(this)
                    }
                }
            }
            save("widget-$name", bitmap)
        }
    }

    /** Through Android's own widget service: resizing changes the content without a new update from the app. */
    @Test
    fun followsItsSize() {
        val context = instrumentation.targetContext
        shell("appwidget grantbind --package ${context.packageName} --user 0")
        val manager = AppWidgetManager.getInstance(context)
        val provider = ComponentName(context, RideWidget::class.java)
        val host = AppWidgetHost(context, 7)
        val id = host.allocateAppWidgetId()
        try {
            assertTrue("Not allowed to place a widget", manager.bindAppWidgetIdIfAllowed(id, provider))
            lateinit var view: AppWidgetHostView
            instrumentation.runOnMainSync {
                host.startListening()
                view = host.createView(context, id, manager.getAppWidgetInfo(id))
            }
            RideWidget.show(context)
            Thread.sleep(3000)
            fun has(width: Int, height: Int, what: Int): Boolean {
                val density = context.resources.displayMetrics.density
                fun exactly(dp: Int) = View.MeasureSpec.makeMeasureSpec((dp * density).toInt(), View.MeasureSpec.EXACTLY)
                instrumentation.runOnMainSync {
                    view.setPadding(0, 0, 0, 0)
                    view.updateAppWidgetSize(Bundle(), listOf(SizeF(width.toFloat(), height.toFloat())))
                    repeat(2) {
                        view.measure(exactly(width), exactly(height))
                        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
                    }
                }
                Thread.sleep(1000)
                return view.findViewById<View>(what) != null
            }
            assertTrue("Record button", has(308, 260, R.id.record))
            assertTrue("Weeks", has(308, 172, R.id.weeks) && !has(308, 172, R.id.record))
            assertTrue("Distance", has(308, 84, R.id.distance) && !has(308, 84, R.id.weeks))
            assertTrue("Flat tiles", has(350, 71, R.id.distance))
            assertTrue("Three flat tiles", has(257, 71, R.id.distance))
            assertTrue("Level", has(230, 84, R.id.level) && !has(230, 84, R.id.distance))
            assertTrue("Only the ring", has(74, 84, R.id.ring) && !has(74, 84, R.id.title))
        } finally {
            instrumentation.runOnMainSync { host.stopListening() }
            host.deleteHost()
        }
    }
}
