package io.github.zglados.sunsetride

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.util.Locale

@Composable
fun GoalsScreen(
    goals: Goals, auto: Boolean, rides: List<Ride>, pauses: List<Pause>, now: Instant,
    onChange: (Goals) -> Unit, onAuto: () -> Unit, onBack: () -> Unit,
) {
    Page("Goals", onBack) {
        item { AutomaticCard(goals, auto, rides, pauses, now, onAuto) }
        item {
            Card("Weekly Distance", Rose) {
                Text("Your goal for 7 days.", color = Soft)
                Stepper("weekly distance", goals.km, "km", Goals.KM, 10) { onChange(goals.copy(km = it)) }
            }
        }
        item {
            Card("Workout window", Mint) {
                Text("Time for the next ride after ${Rules.REST_HOURS} hours of rest. A new length also changes how past breaks count for your level.", color = Soft)
                Stepper("workout window", goals.windowHours, "hours", Goals.WINDOW, 12) { onChange(goals.copy(windowHours = it)) }
            }
        }
        item {
            Card("Consistency", Violet) {
                Text("Rides a week needs to count.", color = Soft)
                Stepper("rides per week", goals.ridesPerWeek, if (goals.ridesPerWeek == 1) "ride" else "rides", Goals.RIDES, 1) {
                    onChange(goals.copy(ridesPerWeek = it))
                }
            }
        }
        if (goals != Goals()) item { Action("Back to the standard goals") { onChange(Goals()) } }
    }
}

@Composable
fun ReminderScreen(reminder: Reminder, background: Boolean, onAllow: () -> Unit, onReminder: (Reminder) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val widgets = remember { AppWidgetManager.getInstance(context) }
    Page("Reminder & widget", onBack, "Settings") {
        item { ReminderCard(reminder, background, onAllow, onReminder) }
        item {
            Card("Home screen widget", Ink) {
                Text("Shows your level and the time left.", color = Soft)
                if (widgets.isRequestPinAppWidgetSupported) {
                    Action("Add to home screen", main = true) {
                        widgets.requestPinAppWidget(ComponentName(context, RideWidget::class.java), null, null)
                    }
                }
                if (background) {
                    Text("It notices new rides by itself, usually within 30 minutes.", color = Soft)
                } else {
                    Text("Without background access it only notices new rides when you open the app.", color = Soft)
                    Action("Allow background access", onClick = onAllow)
                }
            }
        }
    }
}

@Composable
private fun AutomaticCard(goals: Goals, auto: Boolean, rides: List<Ride>, pauses: List<Pause>, now: Instant, onAuto: () -> Unit) = Card("Automatic goals", Ink) {
    val automatic = automaticGoals(rides, now, pauses)
    if (auto) {
        Text("On. They follow your rides of the last 8 weeks and change on Mondays only. Change a value below to set your own goals.", color = Soft)
        if (automatic == Goals()) Text("Until there are at least 5 rides in 3 weeks, the standard goals count. Importing your Strava export helps.", color = Soft)
        return@Card
    }
    Text("Off, you have set your own goals. Automatic ones would be:", color = Soft)
    fun compare(new: Int, now: Int) = if (new == now) "$new, as now" else "$new, now $now"
    Line("Kilometres a week", compare(automatic.km, goals.km))
    Line("Workout window in hours", compare(automatic.windowHours, goals.windowHours))
    Line("Rides per week", compare(automatic.ridesPerWeek, goals.ridesPerWeek))
    Action("Use automatic goals", main = true, onClick = onAuto)
}

@Composable
private fun ReminderCard(reminder: Reminder, background: Boolean, onAllow: () -> Unit, onChange: (Reminder) -> Unit) {
    val context = LocalContext.current
    var refused by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        refused = !granted
        if (granted) onChange(reminder.copy(on = true))
    }
    Card("Reminder before the window ends", Mint) {
        Text("One notification for each workout window. It can come a little late, because Android saves battery.", color = Soft)
        if (reminder.on) {
            Choice(Reminder.LEADS.map { it to "$it hours" }, reminder.leadHours) { onChange(reminder.copy(leadHours = it)) }
            Text("Quiet from", color = Ink, modifier = Modifier.padding(top = 8.dp))
            HourRow("quiet from", reminder.quietFrom) { onChange(reminder.copy(quietFrom = it)) }
            Text("Quiet until", color = Ink, modifier = Modifier.padding(top = 8.dp))
            HourRow("quiet until", reminder.quietTo) { onChange(reminder.copy(quietTo = it)) }
            if (reminder.quietFrom == reminder.quietTo) Text("Same time: no quiet hours.", color = Soft)
            if (!background) {
                Text("Without background access the reminder can come although you have already been riding.", color = Soft)
                Action("Allow background access", onClick = onAllow)
            }
        }
        if (refused || reminder.on && !Reminders.allowed(context)) {
            Text("Notifications are blocked for this app.", color = Warn)
            Action("Open notification settings") {
                context.startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                )
            }
        }
        Action(if (reminder.on) "Turn off" else "Turn on", main = !reminder.on) {
            val permission = Manifest.permission.POST_NOTIFICATIONS
            when {
                reminder.on -> onChange(reminder.copy(on = false))
                Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED -> ask.launch(permission)
                else -> onChange(reminder.copy(on = true))
            }
        }
    }
}

@Composable
private fun HourRow(name: String, hour: Int, onChange: (Int) -> Unit) = StepRow(
    name, String.format(Locale.UK, "%02d:00", hour), less = { onChange((hour + 23) % 24) }, more = { onChange((hour + 1) % 24) },
)

@Composable
internal fun Stepper(name: String, value: Int, unit: String, range: IntRange, step: Int, onChange: (Int) -> Unit) {
    StepRow(
        name, "$value $unit",
        less = { onChange((value - step).coerceIn(range)) }.takeIf { value > range.first },
        more = { onChange((value + step).coerceIn(range)) }.takeIf { value < range.last },
    )
}

/** Two buttons around a value; a button without an action is off. */
@Composable
internal fun StepRow(name: String, label: String, less: (() -> Unit)?, more: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        StepButton("−", "Less $name", less != null) { less?.invoke() }
        Text(
            label, color = Ink, fontSize = 24.sp, fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
        )
        StepButton("+", "More $name", more != null) { more?.invoke() }
    }
}

@Composable
private fun StepButton(sign: String, description: String, enabled: Boolean, onClick: () -> Unit) = Box(
    Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)).background(if (enabled) Panel else Color.Transparent)
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick).semantics { contentDescription = description },
    contentAlignment = Alignment.Center,
) { Text(sign, color = if (enabled) Ink else Soft, fontSize = 26.sp) }
