package io.github.zglados.sunsetride

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal val Background = Color(0xFF1B191B)
internal val CardColor = Color(0xFF0B090B)
internal val Panel = Color(0xFF2B272B)
internal val Track = Color(0xFF242024)
internal val Ink = Color(0xFFF3EFF2)
internal val Soft = Color(0xFFB3ABB1)
internal val Mint = Color(0xFF9CF0CE)
internal val Rose = Color(0xFFF7A6C3)
internal val Violet = Color(0xFFB993FF)
internal val Sand = Color(0xFFF3C98B)
internal val Good = Color(0xFF6FCE6A)
internal val Warn = Color(0xFFFF9A5C)

/** Own line icons on a 24 x 24 grid. */
object Icons {
    const val BIKE = "M1,16a4,4 0 1,0 8,0a4,4 0 1,0 -8,0M15,16a4,4 0 1,0 8,0a4,4 0 1,0 -8,0" +
        "M5,16l4,-7h7l3,7M9,9l3,7l4,-7M7.5,9h3M16,9l-0.6,-3h2.6"
    const val ROAD = "M7,3L3,21M17,3l4,18M12,4v2.5M12,10.5v3M12,17.5v3"
    const val CALENDAR = "M5,5h14a2,2 0 0,1 2,2v12a2,2 0 0,1 -2,2h-14a2,2 0 0,1 -2,-2v-12a2,2 0 0,1 2,-2" +
        "M3,10h18M8,3v4M16,3v4M9,15l2.2,2.2l4,-4"
    const val SCALE = "M6,3h12a3,3 0 0,1 3,3v12a3,3 0 0,1 -3,3h-12a3,3 0 0,1 -3,-3v-12a3,3 0 0,1 3,-3M7.5,9q4.5,-4 9,0M12,11l1.8,-3"
    const val HOURGLASS = "M6,3h12M6,21h12M7,3q0,6 5,9q5,-3 5,-9M7,21q0,-6 5,-9q5,3 5,9"
    const val CLOCK = "M12,3a9,9 0 1,0 9,9M12,7v5l3,2"
    const val TARGET = "M3,12a9,9 0 1,0 18,0a9,9 0 1,0 -18,0M8,12a4,4 0 1,0 8,0a4,4 0 1,0 -8,0M12,1v4M12,19v4M1,12h4M19,12h4"
    const val BACK = "M15,5l-7,7l7,7"
    const val TROPHY = "M7,4h10v5a5,5 0 0,1 -10,0zM7,5.5h-4v1a4,4 0 0,0 4,4M17,5.5h4v1a4,4 0 0,1 -4,4M12,14v6M8,20h8"
    const val PAUSE = "M8,5v14M16,5v14"
    const val BELL = "M6,17v-6a6,6 0 0,1 12,0v6l2,1h-16l2,-1M10,21h4M12,3v2"
    const val RECORD = "M3,12a9,9 0 1,0 18,0a9,9 0 1,0 -18,0M9,12a3,3 0 1,0 6,0a3,3 0 1,0 -6,0"
    const val SETTINGS = "M4,7h9M17,7h3M13,7a2,2 0 1,0 4,0a2,2 0 1,0 -4,0M4,17h3M11,17h9M7,17a2,2 0 1,0 4,0a2,2 0 1,0 -4,0"
    const val BACKUP = "M6,3h9l5,5v11a2,2 0 0,1 -2,2h-12a2,2 0 0,1 -2,-2v-14a2,2 0 0,1 2,-2M8,3v5h6v-5M8,21v-7h8v7"
    const val FLAME = "M12,3q1,4 4,7q2.5,3 1.5,6a6,6 0 0,1 -11,0q-1,-3 1.5,-6q1,1.5 2,2q0,-5 2,-9"
    const val MAP = "M3,6l6,-3l6,3l6,-3v15l-6,3l-6,-3l-6,3zM9,3v15M15,6v15"
    const val IMPORT = "M12,3v11M8,10l4,4l4,-4M4,16v4h16v-4"
}

@Composable
fun LineIcon(path: String, color: Color, size: Dp) {
    val shape = remember(path) { PathParser().parsePathString(path).toPath() }
    Canvas(Modifier.size(size)) {
        scale(this.size.width / 24f, pivot = Offset.Zero) {
            drawPath(shape, color, style = Stroke(2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** Progress ring with a bright tick at its end. */
@Composable
fun Ring(progress: Float, color: Color, icon: String, iconColor: Color = color) {
    Box(Modifier.size(84.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val line = 8.dp.toPx()
            val area = Size(size.width - line, size.height - line)
            val corner = Offset(line / 2, line / 2)
            val sweep = progress.coerceIn(0f, 1f) * 360
            drawArc(Track, 0f, 360f, false, corner, area, style = Stroke(line))
            drawArc(color, -90f, sweep, false, corner, area, style = Stroke(line))
            rotate(sweep) {
                drawLine(Color.White, Offset(center.x, 0f), Offset(center.x, line), 4.dp.toPx())
            }
        }
        LineIcon(icon, iconColor, 36.dp)
    }
}

/** A screen with a back button and a title. */
@Composable
fun Page(title: String, onBack: () -> Unit, backTo: String = "Fitness", content: LazyListScope.() -> Unit) {
    LazyColumn(
        Modifier.fillMaxSize().background(Background).systemBarsPadding().padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { Title(title, onBack, backTo) }
        content()
        item { Text("", Modifier.padding(8.dp)) }
    }
}

@Composable
fun BackButton(backTo: String, onBack: () -> Unit) = Row(
    Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onBack).heightIn(min = 48.dp).padding(end = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    LineIcon(Icons.BACK, Soft, 22.dp)
    Text(backTo, color = Soft)
}

@Composable
fun Title(title: String, onBack: () -> Unit, backTo: String) = Column {
    BackButton(backTo, onBack)
    Text(title, color = Ink, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 6.dp))
}

@Composable
fun Card(title: String, color: Color, onClick: (() -> Unit)? = null, side: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(CardColor)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, color = color, fontSize = 19.sp, fontWeight = FontWeight.Medium)
            content()
        }
        side()
    }
}

@Composable
fun Action(label: String, main: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) = Button(
    onClick = onClick,
    enabled = enabled,
    colors = ButtonDefaults.buttonColors(
        containerColor = if (main) Mint else Panel,
        contentColor = if (main) CardColor else Ink,
    ),
    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
) { Text(label) }

/** Switch between a few options. */
@Composable
fun <T> Choice(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(CardColor)) {
        for ((value, label) in options) {
            val on = value == selected
            Box(
                Modifier.weight(1f).clip(shape).background(if (on) Panel else Color.Transparent)
                    .clickable(role = Role.Tab) { onSelect(value) }.heightIn(min = 48.dp),
                contentAlignment = Alignment.Center,
            ) { Text(label, color = if (on) Ink else Soft, fontWeight = FontWeight.Medium) }
        }
    }
}

@Composable
fun Line(label: String, value: String) = Text("$label: $value", color = if (value == MISSING) Soft else Ink)

@Composable
fun Heading(text: String) =
    Text(text, color = Soft, fontSize = 17.sp, modifier = Modifier.padding(start = 6.dp, top = 10.dp))

@Composable
fun Note(text: String) = Card("Note", Warn) { Text(text, color = Ink) }

fun duration(minutes: Long) = if (minutes < 60) "$minutes min" else "${minutes / 60} h ${minutes % 60} min"

fun date(time: Instant, pattern: String = "EEE d MMM yyyy, HH:mm"): String =
    DateTimeFormatter.ofPattern(pattern, Locale.UK).withZone(ZoneId.systemDefault()).format(time)
