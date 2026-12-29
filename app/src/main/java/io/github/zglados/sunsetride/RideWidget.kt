package io.github.zglados.sunsetride

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.PathParser
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withScale
import androidx.core.graphics.withTranslation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant

/** Home screen widget: level and the time left for the next ride, with more space also the week. Android refreshes it about every 30 minutes. */
class RideWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val app = context.applicationContext
        show(app) // last known state at once, then look for new rides
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (withTimeoutOrNull(8_000) { readNewRides(app) } == true) {
                    show(app)
                    Reminders.plan(app)
                }
            } catch (e: Exception) {
                Log.w("RideWidget", "Could not read new rides", e)
                AppLog.add("Widget: cannot read new rides", e)
            } finally {
                pending.finish()
            }
        }
    }

    /** Before Android 12 the app has to choose the layout itself. */
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = show(context)

    companion object {
        /** Draws the last known progress on all placed widgets. */
        fun show(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, RideWidget::class.java))
            if (ids.isEmpty()) return
            val store = Store(context)
            val state = widgetState(store.progress, store.widgetRides, Instant.now(), store.goals, store.pauses)
            if (Build.VERSION.SDK_INT >= 31) {
                val all = WidgetSize.entries.associate { SizeF(it.width.toFloat(), it.height.toFloat()) to views(context, state, it) }
                manager.updateAppWidget(ids, RemoteViews(all))
            } else {
                for (id in ids) {
                    val options = manager.getAppWidgetOptions(id)
                    // Upright: the smallest width and the largest height
                    val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, WidgetSize.ROW.width)
                    val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, WidgetSize.ROW.height)
                    manager.updateAppWidget(id, views(context, state, WidgetSize.of(width, height)))
                }
            }
        }

        internal fun views(context: Context, state: WidgetState, size: WidgetSize): RemoteViews {
            val fitness = state.fitness
            val text = widgetText(fitness)
            val km = number(state.km, 0, "").trim()
            return RemoteViews(context.packageName, size.layout).apply {
                fun open(view: Int, action: String?) = setOnClickPendingIntent(
                    view,
                    PendingIntent.getActivity(
                        context, if (action == null) 0 else 2,
                        Intent(context, MainActivity::class.java).setAction(action)
                            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    ),
                )
                open(R.id.widget, null)
                val resting = fitness.phase == Phase.REST || fitness.phase == Phase.PAUSED
                val color = if (resting) Color.WHITE else Mint.toArgb()
                setImageViewBitmap(R.id.ring, ring(fitness.levelProgress, color, Icons.BIKE, Mint.toArgb(), text.chip.takeIf { size == WidgetSize.ONE }))
                setContentDescription(R.id.ring, "Level ${fitness.level} of 4" + if (size == WidgetSize.ONE) ", ${text.title}, ${text.detail}" else "")
                if (size == WidgetSize.ONE) return@apply
                val small = size == WidgetSize.SMALL
                setTextViewText(R.id.title, if (small) text.short else text.title)
                setTextViewText(R.id.detail, if (small) text.shortDetail else text.detail)
                if (small || size == WidgetSize.SQUARE) return@apply
                setTextViewText(R.id.level, "Level ${fitness.level}/4")
                setViewVisibility(R.id.bar, if (fitness.phase == Phase.OPEN) View.VISIBLE else View.GONE)
                setProgressBar(R.id.bar, 100, (fitness.windowLeft * 100).toInt(), false)
                if (size == WidgetSize.ROW) return@apply
                setImageViewBitmap(R.id.distance_ring, ring((state.km / state.goalKm).toFloat(), Rose.toArgb(), Icons.ROAD))
                setContentDescription(R.id.distance_ring, "$km of ${state.goalKm} km in 7 days")
                setTextViewText(R.id.distance, if (size == WidgetSize.WIDE) "$km km" else "$km / ${state.goalKm} km")
                if (size == WidgetSize.WIDE) return@apply
                setImageViewBitmap(R.id.weeks_ring, ring(state.weeks / 4f, Violet.toArgb(), Icons.CALENDAR))
                setTextViewText(R.id.weeks, if (state.weeks == 1) "1 week" else "${state.weeks} weeks")
                if (size == WidgetSize.BIG) return@apply
                setImageViewBitmap(R.id.chart, chart(state.weekKm))
                open(R.id.record, RecordingService.START)
            }
        }

        /** With [text] in the middle the icon moves up. */
        private fun ring(share: Float, color: Int, icon: String, iconColor: Int = color, text: String? = null): Bitmap {
            val size = 192f
            val line = 17f
            val bitmap = createBitmap(size.toInt(), size.toInt())
            val canvas = Canvas(bitmap)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = line
                this.color = Panel.toArgb()
            }
            val edge = line / 2
            canvas.drawArc(edge, edge, size - edge, size - edge, 0f, 360f, false, paint)
            paint.color = color
            canvas.drawArc(edge, edge, size - edge, size - edge, -90f, share.coerceIn(0f, 1f) * 360, false, paint)
            paint.color = iconColor
            paint.strokeWidth = 2f
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeJoin = Paint.Join.ROUND
            val scale = if (text == null) 3.6f else 2.9f
            canvas.withTranslation(size / 2 - 12 * scale, if (text == null) size / 2 - 12 * scale else 27f) {
                withScale(scale, scale) { drawPath(PathParser().parsePathString(icon).toPath().asAndroidPath(), paint) }
            }
            if (text != null) {
                val letters = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.color = Ink.toArgb()
                    textAlign = Paint.Align.CENTER
                    typeface = Typeface.DEFAULT_BOLD
                    textSize = 42f
                }
                val space = 132f
                letters.textSize *= (space / letters.measureText(text)).coerceAtMost(1f)
                canvas.drawText(text, size / 2, 130f, letters)
            }
            return bitmap
        }

        /** Distance of the last 8 weeks, this one is bright. */
        private fun chart(weeks: List<Double>): Bitmap {
            val height = 156f
            val bar = 81f
            val step = 99f
            val bitmap = createBitmap((step * weeks.size - (step - bar)).toInt(), height.toInt())
            val canvas = Canvas(bitmap)
            val most = weeks.max().coerceAtLeast(1.0)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            weeks.forEachIndexed { i, km ->
                val top = height - (km / most * height).toFloat().coerceAtLeast(6f)
                paint.color = Mint.copy(alpha = if (i == weeks.lastIndex) 1f else .55f).toArgb()
                canvas.drawRoundRect(i * step, top, i * step + bar, height + 12, 9f, 9f, paint)
            }
            return bitmap
        }
    }
}
