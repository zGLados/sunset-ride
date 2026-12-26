package io.github.zglados.sunsetride

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun RecordsScreen(records: Records, onBack: () -> Unit) = Page("Records", onBack) {
    item {
        Card("Best values", Sand) {
            fun rideDay(ride: Ride) = date(ride.start, "d MMM yyyy")
            Best("Longest distance", records.longest?.let { number(it.km, 1, "km") }, records.longest?.let(::rideDay))
            Best("Longest time", records.longestTime?.let { duration(it.countedMinutes.toLong()) }, records.longestTime?.let(::rideDay))
            Best("Most climb in a ride", records.climb?.let { number(it.climbMeters, 0, "m") }, records.climb?.let(::rideDay))
            Best("Best week", records.bestWeek?.let { number(it.km, 0, "km") }, records.bestWeek?.let { "from ${day(it.monday)}" })
            Best(
                "Most weeks in a row", records.streak?.let { "${it.weeks}" },
                records.streak?.let { "${day(it.firstMonday)} to ${day(it.lastMonday.plusDays(6))}" },
            )
            Best("All rides", records.totalKm.takeIf { it > 0 }?.let { number(it, 0, "km") }, null)
        }
    }
    item { Text("Weeks run from Monday to Sunday. Weeks in a row depend on your goal for rides per week.", color = Soft, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 6.dp)) }
    if (records.next.isNotEmpty()) {
        item { Heading("Next badges") }
        items(records.next) { BadgeRow(it) }
    }
    item { Heading("Your badges") }
    if (records.earned.isEmpty()) item { Text("None yet. Your next ride brings you closer.", color = Ink, modifier = Modifier.padding(6.dp)) }
    items(records.earned.sortedByDescending { it.earned }) { BadgeRow(it) }
}

private fun day(date: LocalDate) = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.UK).format(date)

@Composable
private fun Best(label: String, value: String?, detail: String?) = Row(
    Modifier.fillMaxWidth().padding(vertical = 5.dp), Arrangement.SpaceBetween, Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f).padding(end = 12.dp)) {
        Text(label, color = Ink)
        if (detail != null) Text(detail, color = Soft, fontSize = 14.sp)
    }
    Text(value ?: "No data yet", color = if (value == null) Soft else Ink, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun BadgeRow(badge: Badge) {
    val (icon, color) = when (badge.kind) {
        BadgeKind.RIDE -> Icons.BIKE to Mint
        BadgeKind.WEEK -> Icons.ROAD to Rose
        BadgeKind.STREAK -> Icons.CALENDAR to Violet
        BadgeKind.TOTAL -> Icons.TARGET to Sand
        BadgeKind.LEVEL -> Icons.TROPHY to Mint
    }
    val earned = badge.earned
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(CardColor).padding(12.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(52.dp).clip(CircleShape).background(if (earned != null) color else Panel), contentAlignment = Alignment.Center) {
            LineIcon(icon, if (earned != null) CardColor else Soft, 28.dp)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(badge.title, color = Ink, fontWeight = FontWeight.Medium)
            Text(if (earned != null) date(earned, "d MMM yyyy") else badge.state, color = Soft, fontSize = 14.sp)
            if (earned == null) {
                val round = RoundedCornerShape(3.dp)
                Box(Modifier.fillMaxWidth().height(6.dp).clip(round).background(Track)) {
                    Box(Modifier.fillMaxWidth((badge.current / badge.target).toFloat().coerceIn(0f, 1f)).fillMaxHeight().clip(round).background(color))
                }
            }
        }
    }
}
