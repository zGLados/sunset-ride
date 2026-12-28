package io.github.zglados.sunsetride

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import org.mapsforge.core.graphics.Cap
import org.mapsforge.core.graphics.GraphicFactory
import org.mapsforge.core.graphics.Join
import org.mapsforge.core.graphics.Style
import org.mapsforge.core.graphics.TileBitmap
import org.mapsforge.core.model.BoundingBox
import org.mapsforge.core.model.Dimension
import org.mapsforge.core.model.LatLong
import org.mapsforge.core.util.LatLongUtils
import org.mapsforge.map.android.graphics.AndroidGraphicFactory
import org.mapsforge.map.android.rendertheme.AssetsRenderTheme
import org.mapsforge.map.android.util.AndroidUtil
import org.mapsforge.map.android.view.MapView
import org.mapsforge.map.datastore.MultiMapDataStore
import org.mapsforge.map.layer.download.TileDownloadLayer
import org.mapsforge.map.layer.download.tilesource.OpenStreetMapMapnik
import org.mapsforge.map.layer.overlay.FixedPixelCircle
import org.mapsforge.map.layer.overlay.Polyline
import org.mapsforge.map.reader.MapFile
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream

private const val WEEK = 7 * 24 * 60 * 60_000L

/** The route, with a map below it if the user has chosen one. While recording it follows the rider and cannot be moved by accident. */
@Composable
fun RideMap(route: List<RoutePoint>, follow: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val maps = remember { Maps(context) }
    val files = remember { if (maps.mode == MapMode.FILE) maps.files() else emptyList() }
    val live = remember { maps.mode == MapMode.LIVE }
    var zoom by rememberSaveable { mutableIntStateOf(16) }
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(CardColor).semantics { contentDescription = "Route" }) {
        if (route.isEmpty()) {
            Text(if (follow) "Waiting for the first position" else "No route saved", color = Soft, modifier = Modifier.align(Alignment.Center))
        } else if (live || files.isNotEmpty()) {
            AndroidView(
                factory = { RouteView(it, if (live) null else files, follow) },
                modifier = Modifier.fillMaxSize(),
                update = { it.show(route, zoom) },
                onRelease = { it.destroyAll() },
            )
            Text(
                "© OpenStreetMap contributors", color = Ink, fontSize = 11.sp,
                modifier = Modifier.align(Alignment.BottomStart).padding(6.dp).background(CardColor.copy(alpha = .7f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            )
            if (follow) {
                Column(Modifier.align(Alignment.BottomEnd).padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ZoomButton("+", "Zoom in") { zoom = (zoom + 1).coerceAtMost(RouteView.CLOSEST) }
                    ZoomButton("−", "Zoom out") { zoom = (zoom - 1).coerceAtLeast(RouteView.FARTHEST) }
                }
            }
        } else {
            Line(route)
        }
    }
}

@Composable
private fun ZoomButton(sign: String, description: String, onClick: () -> Unit) = Box(
    Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).background(Panel.copy(alpha = .9f)).clickable(role = Role.Button, onClick = onClick)
        .semantics { contentDescription = description },
    contentAlignment = Alignment.Center,
) { Text(sign, color = Ink, fontSize = 24.sp) }

/** The whole route without a map. */
@Composable
private fun Line(route: List<RoutePoint>) = Canvas(Modifier.fillMaxSize()) {
    val frame = RouteFrame(route, size.width, size.height, 28.dp.toPx())
    fun place(p: RoutePoint) = frame.place(p).let { (x, y) -> Offset(x, y) }
    for (line in route.lines()) {
        val path = Path()
        line.forEachIndexed { i, p -> place(p).let { if (i == 0) path.moveTo(it.x, it.y) else path.lineTo(it.x, it.y) } }
        drawPath(path, Mint, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    drawCircle(Soft, 5.dp.toPx(), place(route.first()))
    drawCircle(CardColor, 9.dp.toPx(), place(route.last()))
    drawCircle(Ink, 6.dp.toPx(), place(route.last()))
}

/** A map with the route on it. Without [files] the map comes from OpenStreetMap's server. */
@SuppressLint("ViewConstructor")
private class RouteView(context: Context, files: List<File>?, private val follow: Boolean) : MapView(context) {
    private val factory = AndroidGraphicFactory.INSTANCE
    private val density = resources.displayMetrics.density
    private var online: TileDownloadLayer? = null
    private val lines = mutableListOf<Polyline>()
    private val rider = FixedPixelCircle(LatLong(0.0, 0.0), 7f, fill(Ink.toArgb()), stroke(CardColor.toArgb(), 3f))
    private var shown: List<RoutePoint>? = null
    private var loggedVisible = false

    init {
        isClickable = !follow
        setBuiltInZoomControls(false)
        mapScaleBar.isVisible = false
        setZoomLevelMin(FARTHEST.toByte())
        setZoomLevelMax(CLOSEST.toByte())
        model.displayModel.backgroundColor = Background.toArgb()
        val position = model.mapViewPosition
        val tileSize = model.displayModel.tileSize
        if (files != null) {
            val store = MultiMapDataStore(MultiMapDataStore.DataPolicy.RETURN_ALL)
            for (file in files) if (Maps.dateOf(file) != null) store.addMapDataStore(MapFile(file), false, false)
            val cache = AndroidUtil.createTileCache(context, context.cacheDir, "map-file", tileSize, 1f, model.frameBufferModel.overdrawFactor, false)
            addLayer(AndroidUtil.createTileRendererLayer(cache, position, store, AssetsRenderTheme(context.assets, "", "dark.xml")))
        } else {
            val cache = AndroidUtil.createTileCache(context, context.cacheDir, "map-live", tileSize, 1f, model.frameBufferModel.overdrawFactor, true)
            val source = object : OpenStreetMapMapnik(arrayOf("tile.openstreetmap.org"), 443) {
                override fun getParallelRequestsLimit() = 2
            }
            source.userAgent = Maps.userAgent(context)
            online = TileDownloadLayer(cache, position, source, DarkTiles(factory)).also {
                it.cacheTimeToLive = WEEK // the server's rules ask for at least 7 days
                addLayer(it)
            }
        }
        addLayer(rider)
    }

    fun show(route: List<RoutePoint>, zoom: Int) {
        if (follow) setZoomLevel(zoom.toByte())
        if (route === shown) return
        val first = shown == null
        shown = route
        val parts = route.lines()
        while (lines.size < parts.size) {
            val line = Polyline(stroke(Mint.toArgb(), 5f), factory)
            lines += line
            layerManager.layers.add(layerManager.layers.size() - 1, line) // below the rider
        }
        // Only the last line grows
        for (i in (if (first) 0 else parts.lastIndex)..parts.lastIndex) lines[i].setPoints(parts[i].map { LatLong(it.lat, it.lon) })
        val end = LatLong(route.last().lat, route.last().lon)
        rider.setLatLong(end)
        if (follow) setCenter(end) else if (first) post { showAll(route) }
        layerManager.redrawLayers()
    }

    private fun showAll(route: List<RoutePoint>) {
        if (width == 0 || height == 0) return
        val box = BoundingBox(route.minOf { it.lat }, route.minOf { it.lon }, route.maxOf { it.lat }, route.maxOf { it.lon })
        val zoom = LatLongUtils.zoomForBounds(Dimension(width * 9 / 10, height * 9 / 10), box, model.displayModel.tileSize)
        setCenter(box.centerPoint)
        setZoomLevel(zoom.toInt().coerceIn(FARTHEST, CLOSEST).toByte())
    }

    /** No downloads while nobody is looking. */
    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE) online?.onResume() else online?.onPause()
        val visible = visibility == VISIBLE
        if (visible != loggedVisible) {
            loggedVisible = visible
            AppLog.add("Map ${if (visible) "visible" else "hidden"}: ${Maps(context)}, ${if (follow) "recording" else "saved ride"}")
        }
    }

    private fun stroke(color: Int, width: Float) = factory.createPaint().apply {
        this.color = color
        strokeWidth = width * density
        setStyle(Style.STROKE)
        setStrokeCap(Cap.ROUND)
        setStrokeJoin(Join.ROUND)
    }

    private fun fill(color: Int) = factory.createPaint().apply {
        this.color = color
        setStyle(Style.FILL)
    }

    companion object {
        const val FARTHEST = 7
        const val CLOSEST = 18
    }
}

/** Turns the bright pictures of OpenStreetMap's server dark, once before they are saved. */
private class DarkTiles(private val factory: GraphicFactory) : GraphicFactory by factory {
    override fun createTileBitmap(inputStream: InputStream, tileSize: Int, hasAlpha: Boolean): TileBitmap {
        val bright = BitmapFactory.decodeStream(inputStream) ?: return factory.createTileBitmap(inputStream, tileSize, hasAlpha)
        val dark = Bitmap.createBitmap(bright.width, bright.height, Bitmap.Config.ARGB_8888)
        Canvas(dark).drawBitmap(bright, 0f, 0f, Paint().apply { colorFilter = ColorMatrixColorFilter(DARK) })
        val out = ByteArrayOutputStream()
        dark.compress(Bitmap.CompressFormat.PNG, 100, out)
        return factory.createTileBitmap(ByteArrayInputStream(out.toByteArray()), tileSize, hasAlpha)
    }

    private companion object {
        /**
         * Upside down, so white becomes the background colour of the app, and the hue turned by half a circle,
         * so water stays blue and forest stays green.
         */
        val DARK = ColorMatrix().apply {
            setSaturation(.6f)
            postConcat(
                ColorMatrix(
                    floatArrayOf(
                        .459f, -1.144f, -.115f, 0f, 231f,
                        -.341f, -.344f, -.115f, 0f, 229f,
                        -.341f, -1.144f, .685f, 0f, 231f,
                        0f, 0f, 0f, 1f, 0f,
                    ),
                ),
            )
        }
    }
}
