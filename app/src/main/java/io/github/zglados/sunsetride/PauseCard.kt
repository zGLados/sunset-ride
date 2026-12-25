package io.github.zglados.sunsetride

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

@Composable
fun PauseCard(pauses: List<Pause>, rides: List<Ride>, now: Instant, onChange: (List<Pause>) -> Unit) {
    val running = pauses.firstOrNull { it.end == null }
    if (running != null) {
        Card("Paused", Sand) {
            Text("Since ${date(running.start, "EEE d MMM, HH:mm")}. The clock stands still and you lose no points. Your next ride ends the pause.", color = Soft)
            Action("Resume", main = true) {
                onChange(pauses.map { if (it == running) it.copy(end = maxOf(Instant.now(), it.start)) else it })
            }
        }
        return
    }
    val zone = ZoneId.systemDefault()
    val today = now.atZone(zone).toLocalDate()
    val earliest = earliestPause(rides, pauses, now)
    val most = ChronoUnit.DAYS.between(earliest.atZone(zone).toLocalDate(), today).toInt()
    var chosen by remember { mutableIntStateOf(0) }
    val days = chosen.coerceIn(0, most)
    fun start(at: Instant) = if (days == 0) at else maxOf(today.minusDays(days.toLong()).atStartOfDay(zone).toInstant(), earliest)
    Card("Pause", Sand) {
        Text("Sick or on holiday? A pause stops the clock, so your level does not drop.", color = Soft)
        if (most > 0) {
            StepRow(
                "days back", if (days == 0) "From now" else "From ${date(start(now), "EEE d MMM")}",
                less = { chosen = days - 1 }.takeIf { days > 0 }, more = { chosen = days + 1 }.takeIf { days < most },
            )
        }
        Action("Start pause") {
            onChange(pauses + Pause(start(Instant.now()), null))
            chosen = 0
        }
    }
}

@Composable
fun PastPause(pause: Pause, onRemove: () -> Unit) = Card("${date(pause.start, "d MMM yyyy")} to ${date(pause.end!!, "d MMM yyyy")}", Ink) {
    Action("Remove this pause", onClick = onRemove)
}
