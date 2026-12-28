package io.github.zglados.sunsetride

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The route of a saved recording on a map that can be moved. */
@Composable
fun RouteScreen(ride: Recording?, onBack: () -> Unit) {
    val context = LocalContext.current
    var route by remember(ride?.id) { mutableStateOf<List<RoutePoint>?>(null) }
    LaunchedEffect(ride?.id) {
        route = withContext(Dispatchers.IO) { ride?.let { routeOf(RideDatabase.get(context).recordings().points(it.id)) }.orEmpty() }
    }
    Column(
        Modifier.fillMaxSize().background(Background).systemBarsPadding().padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Title(ride?.let { date(it.start, "EEE d MMM yyyy") } ?: "Route", onBack, "Back")
        route?.let { RideMap(it, follow = false, Modifier.fillMaxWidth().weight(1f)) }
        if (ride != null) {
            val climb = if (ride.climbMeters >= 1) ", ${number(ride.climbMeters, 0, "m up")}" else ""
            Text(
                "${number(ride.km, 1, "km")}, ${duration(roundedMinutes(ride.movingMillis))}$climb",
                color = Ink, modifier = Modifier.padding(start = 6.dp, bottom = 14.dp),
            )
        }
    }
}
