package io.github.zglados.sunsetride

import android.appwidget.AppWidgetManager
import android.content.ComponentName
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
import androidx.compose.runtime.remember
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

@Composable
fun GoalsScreen(goals: Goals, rides: List<Ride>, now: Instant, background: Boolean, onAllow: () -> Unit, onChange: (Goals) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val widgets = remember { AppWidgetManager.getInstance(context) }
    Page("Goals & widget", onBack) {
        item { SuggestionCard(goals, suggestGoals(rides, now), onChange) }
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
        item { Heading("Home screen widget") }
        item {
            Card("Workout window widget", Ink) {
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
private fun SuggestionCard(goals: Goals, suggestion: Goals?, onChange: (Goals) -> Unit) = Card("Suggested from your rides", Ink) {
    if (suggestion == null) {
        Text("Needs at least 5 rides in 3 of the last 8 weeks. Importing your Strava export helps.", color = Soft)
        return@Card
    }
    Text("Based on the weeks you rode in the last 8 weeks. Your goals only change when you tap the button.", color = Soft)
    fun compare(new: Int, now: Int) = if (new == now) "$new, as now" else "$new, now $now"
    Line("Kilometres a week", compare(suggestion.km, goals.km))
    Line("Workout window in hours", compare(suggestion.windowHours, goals.windowHours))
    Line("Rides per week", compare(suggestion.ridesPerWeek, goals.ridesPerWeek))
    if (suggestion != goals) Action("Use these goals", main = true) { onChange(suggestion) }
}

@Composable
private fun Stepper(name: String, value: Int, unit: String, range: IntRange, step: Int, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        StepButton("−", "Less $name", value > range.first) { onChange((value - step).coerceIn(range)) }
        Text(
            "$value $unit", color = Ink, fontSize = 24.sp, fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
        )
        StepButton("+", "More $name", value < range.last) { onChange((value + step).coerceIn(range)) }
    }
}

@Composable
private fun StepButton(sign: String, description: String, enabled: Boolean, onClick: () -> Unit) = Box(
    Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)).background(if (enabled) Panel else Color.Transparent)
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick).semantics { contentDescription = description },
    contentAlignment = Alignment.Center,
) { Text(sign, color = if (enabled) Ink else Soft, fontSize = 26.sp) }
