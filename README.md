<div align="center">

<img src="docs/images/icon.svg" width="96" alt="Sunset Ride app icon">

# Sunset Ride

**Your bike rides as a game: levels, progress rings and a workout window that runs out if you do not ride.**

[![Newest version](https://img.shields.io/github/v/release/zGLados/sunset-ride?label=version&color=9CF0CE&labelColor=0B090B)](https://github.com/zGLados/sunset-ride/releases)
[![Tests](https://img.shields.io/github/actions/workflow/status/zGLados/sunset-ride/android.yml?branch=main&label=tests&labelColor=0B090B)](https://github.com/zGLados/sunset-ride/actions/workflows/android.yml)
![Android 9 or newer](https://img.shields.io/badge/Android-9%2B-F3C98B?labelColor=0B090B)
[![License: MIT](https://img.shields.io/badge/license-MIT-B993FF?labelColor=0B090B)](LICENSE)

[![Download the APK](https://img.shields.io/badge/Download-APK-9CF0CE?style=for-the-badge&labelColor=0B090B)](https://github.com/zGLados/sunset-ride/releases/latest/download/sunset-ride.apk)

<a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22io.github.zglados.sunsetride%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FzGLados%2Fsunset-ride%22%2C%22author%22%3A%22zGLados%22%2C%22name%22%3A%22Sunset%20Ride%22%2C%22additionalSettings%22%3A%22%7B%5C%22appName%5C%22%3A%5C%22Sunset%20Ride%5C%22%2C%5C%22appAuthor%5C%22%3A%5C%22zGLados%5C%22%2C%5C%22about%5C%22%3A%5C%22Bike%20rides%20and%20weight%20from%20Health%20Connect%20with%20levels%2C%20goals%20and%20records%5C%22%7D%22%7D"><img src="docs/images/obtainium.png" height="48" alt="Get it on Obtainium"></a>

<img src="docs/images/app.png" alt="Overview with levels and progress rings, a running recording, and the ride history">

<sub>Screenshots from the Android emulator with sample data.</sub>

</div>

Sunset Ride is an Android app for cyclists. It reads rides and weight from Health Connect, where Strava and other apps can put them, and records rides itself. The look is inspired by fitness apps on video game phones. **Your rides and your weight stay on your phone.** The internet is used for maps only, and only if you choose one.

> [!NOTE]
> This is an early version and the name is a working title. Ride recording is still being tested. If Strava records the same ride, it counts once.

## What it does

| | |
| --- | --- |
| 🚴 **Ride Workout** | Ride 15 minutes in a day to complete the workout. After 24 hours of rest a window opens for the next ride. Miss it and your level drops slowly. |
| ⏺️ **Ride recording** | Speed, distance, ride time without stops and climb with GPS, also with the screen off. Big numbers for the handlebar, and the speed in the notification. |
| 🗺️ **Map** | Your route while you ride and afterwards: as a line, on a downloaded map that works offline, or on a live map from OpenStreetMap. |
| 🎯 **Goals that fit you** | Weekly distance, workout window and rides per week follow your last 8 weeks, or you set your own. |
| 🏆 **Records & badges** | Best rides, best week and longest streak, from all your rides. |
| ⚖️ **Weight & calories** | 7-day average of your weigh-ins. Missing calories are estimated and marked with "ca.". |
| ⏰ **Widget & reminder** | Your level and the time left on the home screen, from 1 × 1 to 4 × 3 tiles: the bigger the widget, the more of your week it shows. And one notification before the window ends. |
| 🏖️ **Pause** | Sick or on holiday? Stop the clock, also up to 7 days back, and keep your level. |
| 📦 **Backup** | One file takes your rides and goals to a new phone. |

<div align="center">
<img src="docs/images/details.png" alt="Records and badges, goals, and the weight trend">
<br><br>
<img src="docs/images/widget.png" width="760" alt="The home screen widget in seven sizes, from a ring to rings, week bars and a record button">
</div>

<details>
<summary><b>How the numbers are worked out</b></summary>

- **Workout:** short rides on one day are added up. Stops do not count: if the riding time is not known, it is at most what the distance takes at 12 km/h. Own recordings also leave out everything below 6 km/h, such as walking when you forgot to finish the ride. You can change that limit from 3 to 10 km/h in the settings, it counts from the next recording. The window is 48 hours long unless you or the automatic goals change it.
- **Consistency:** weeks in a row with enough rides, at least 2 by default.
- **Automatic goals** change on Mondays only. Without enough rides the standard goals count (80 km, 48 hours, 2 rides).
- **Calories** come from Health Connect or the Strava import. If an outdoor ride comes without, they are estimated from weight, distance and ride time ([MET values](https://pacompendium.com/bicycling/)), adjusted to your rides that came with calories.
- **Climb** of recorded rides is smoothed, because GPS heights are noisy. Heights below that limit and in the first minute are ignored, and a climb counts from 4 m. When you finish a ride, the climb of its last 30 seconds is taken off again, because the height often goes wrong next to buildings. Strava uses its own height map instead, so its numbers differ.
- **Reminder:** off by default, 6, 12 or 24 hours before the window ends, never during your quiet hours.
- **Ride data in the notification:** speed, distance, ride time and average, also on the lock screen without unlocking. With Android 16 or newer it is a live update, which some phones also show on the always-on display. It holds no positions, changes at most every 3 seconds, and can be turned off in the settings. It makes no sound, but counts as a normal notification, so it also shows where silent ones are hidden on the lock screen.
- **Recording over the lock screen:** off by default. Turned on, the running recording is there as soon as you wake the phone. The rest of the app stays locked.
- **Interrupted recording:** if Android stops the app, you get a message and a tap goes on. There is no upload to Strava.

Levels are game values, not a fitness measurement.

</details>

## Install and update

1. [Download the newest APK](https://github.com/zGLados/sunset-ride/releases/latest/download/sunset-ride.apk) and open it on your phone. You need Android 9 or newer with Health Connect.
2. Allow access to Health Connect, and connect Strava or your scale there.

**Automatic updates:** [Obtainium](https://github.com/ImranR98/Obtainium) is a free app that watches the releases here and tells you about new versions. With Obtainium on your phone, **[add Sunset Ride to Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22io.github.zglados.sunsetride%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FzGLados%2Fsunset-ride%22%2C%22author%22%3A%22zGLados%22%2C%22name%22%3A%22Sunset%20Ride%22%2C%22additionalSettings%22%3A%22%7B%5C%22appName%5C%22%3A%5C%22Sunset%20Ride%5C%22%2C%5C%22appAuthor%5C%22%3A%5C%22zGLados%5C%22%2C%5C%22about%5C%22%3A%5C%22Bike%20rides%20and%20weight%20from%20Health%20Connect%20with%20levels%2C%20goals%20and%20records%5C%22%7D%22%7D)**. Name, developer and address are already filled in.

Without it, **Settings** shows the installed version and downloads the newest one in your browser. New versions install over the old one and keep your data.

## Maps

<img src="docs/images/maps.png" align="right" width="440" alt="A running recording and a saved ride on the downloaded map">

Choose under **Settings**, **Map** what is below your route:

- **No map** (standard): only the line. The app does not use the internet.
- **Download:** a federal state of Germany, from 14 MB (Bremen) to 614 MB (Nordrhein-Westfalen), by Wi-Fi unless you allow mobile data. It works without a connection, and nobody sees where you ride.
- **Live:** loads the parts you look at from openstreetmap.org. The server sees your internet address and which parts you load.

Map data © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright), ODbL. The regions are made by [mapsforge](https://github.com/mapsforge/mapsforge), which also draws them (LGPL-3.0), and come from the mirror of the Esslingen University of Applied Sciences.

<br clear="right">

## Move to a new phone

<img src="docs/images/settings.png" align="right" width="440" alt="Settings and the backup screen">

1. On the old phone: **Settings**, **Backup**, **Save backup**. Keep the file where the new phone can reach it, for example in your cloud.
2. On the new phone: install the app, then **Settings**, **Backup**, **Choose backup file**. You see what is in it before it is loaded. Rides that are already there are not added twice.
3. Rides from other apps and your weight are in Health Connect, not in this file. Move them [in Health Connect itself](https://support.google.com/android/answer/15323271).

The file holds recorded rides, imported Strava rides, goals, pauses, reminder, badges and profile picture. Downloaded maps are not in it.

> [!WARNING]
> The backup contains your GPS tracks and shows where you live. Keep it private.

<br clear="right">

## Import old rides from Strava

Health Connect may not hold rides from before you connected Strava. The app can add them from Strava's account export:

1. Request the download of your data on the Strava website (account settings). Only use the download: the same page can also delete your account.
2. Save the ZIP file on your phone and tap **Settings**, **Import & Health Connect**, then **Import Strava export**.
3. Check the preview, then save.

Only bike rides are imported (date, name, duration, distance, climb, calories). GPS tracks are not read. A ride that is also in Health Connect counts once, and importing again does not create duplicates. Everything stays on the phone. English and German exports are supported so far.

## Privacy

- No account, no ads, no tracking. Rides and weight are never uploaded.
- The internet is used for maps only, and only after you have chosen a live map or a download. Android still lists the permission.
- Rides from Health Connect are read fresh and never copied.
- Only your goals are part of Android's own backup to your Google account, if you use it. Everything else leaves the phone only in files you save or share yourself.
- **Test data** under **Settings** is a ZIP file that helps to find errors: rides, weight, goals, phone model and sensors, chosen map and a log. GPS tracks are only in it if you switch them on.

## Build

You need JDK 17 and the Android SDK (platform 36).

```sh
./gradlew :app:testDebugUnitTest           # logic tests
./gradlew :app:assembleRelease             # APK in app/build/outputs/apk/release/
./gradlew :app:connectedDebugAndroidTest   # test on an emulator, writes sample data to Health Connect
```

GitHub Actions runs all of them on every push of code. A `v*` tag publishes the APK; tags with a dash such as `v0.1.0-test.1` become pre-releases.

---

<sub>This is an independent fan project. It is not affiliated with or endorsed by Rockstar Games, Take-Two Interactive or Strava, and contains none of their assets. Licensed under the [MIT License](LICENSE).</sub>
