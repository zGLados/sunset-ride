# Sunset Ride

Android app idea for cyclists: rides and body weight from Health Connect, shown with levels, progress rings and a workout window that runs out if you do not ride. The look is inspired by fitness apps on video game phones. Working title.

![The app with sample data: overview with levels, ride history and weight trend](docs/images/app.png)

*Screenshots from the Android emulator with sample data.*

## Status

Early version. [Download the newest APK](https://github.com/zGLados/sunset-ride/releases/latest/download/sunset-ride.apk) or look at all [releases](https://github.com/zGLados/sunset-ride/releases). It only reads Health Connect and has no internet permission.

- **Ride Workout:** at least 15 minutes of riding in a day complete the workout, short rides are added up. After 24 hours of rest a 48-hour window opens for the next ride (adjustable). Miss it and your level drops slowly. Stops do not count: if the riding time is not known, it is at most what the distance takes at 12 km/h.
- **Ride recording** (new, still being tested): speed, distance, ride time without stops and climb with GPS, also with the screen off. If Android stops the app, you get a message and a tap goes on. A ride that Strava records too counts once. No map and no upload to Strava.
- **Weekly Distance** (goal: 80 km in 7 days) and **Consistency** (weeks in a row with at least 2 rides).
- **Goals & widget:** weekly distance, length of the workout window and rides per week follow your last 8 weeks and change on Mondays only. Without enough rides the standard goals count (80 km, 48 hours, 2 rides), and you can always set your own. The home screen widget shows your level and the time left for the next ride.
- **Pause:** sick or on holiday? A pause stops the clock, also up to 7 days back, so your level does not drop. Your next ride ends it.
- **Reminder** (off by default): one notification 6, 12 or 24 hours before the window ends, never during your quiet hours.
- **Records:** best rides, best week, longest streak and badges, worked out from all your rides, imported ones included.
- **Profile picture:** tap the picture at the top right to choose your own. A small copy stays on the phone.
- **Calories:** taken from Health Connect or the Strava import. If an outdoor ride comes without, the app estimates them from weight, distance and ride time ([MET values](https://pacompendium.com/bicycling/)) and marks them with "ca.", adjusted to your rides that came with calories.
- **New versions:** **Settings** shows the installed version and opens the download of the newest one in your browser. It installs over the old one and keeps your data. The app itself stays offline, so it cannot tell you that there is a new version.
- **Test data:** under **Settings** you can share or save a ZIP file that helps to find errors: rides, weight, goals, phone model and a log. GPS tracks are only in it if you switch them on. Nothing is sent by itself.
- **Weight:** 7-day average from the weigh-ins in Health Connect.

![An interrupted recording on the overview and on its own page, and a running recording with a simulated ride](docs/images/recording.png)

![Goals screen, and the widget while resting and with an open workout window](docs/images/goals-widget.png)

![A running pause on the overview and the Ride Workout page, and the records with the next badges](docs/images/pause-records.png)

![Settings with the import, the installed version and the test data to share or save](docs/images/settings.png)

Your goals are part of Android's backup to your Google account, if you use it. Rides, recorded tracks, weight, levels, pauses and the reminder settings are not; they stay on the phone.

Levels are game values, not a fitness measurement. The first design is still there as a clickable [prototype](prototype/index.html).

## Automatic updates with Obtainium

[Obtainium](https://github.com/ImranR98/Obtainium) is a free app that watches the releases here and tells you about new versions. With Obtainium on your phone, open this link there. Name, developer and address are already filled in:

**[Add Sunset Ride to Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22io.github.zglados.sunsetride%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FzGLados%2Fsunset-ride%22%2C%22author%22%3A%22zGLados%22%2C%22name%22%3A%22Sunset%20Ride%22%2C%22additionalSettings%22%3A%22%7B%5C%22appName%5C%22%3A%5C%22Sunset%20Ride%5C%22%2C%5C%22appAuthor%5C%22%3A%5C%22zGLados%5C%22%2C%5C%22about%5C%22%3A%5C%22Bike%20rides%20and%20weight%20from%20Health%20Connect%20with%20levels%2C%20goals%20and%20records%5C%22%7D%22%7D)**

## Import old rides from Strava

Health Connect may not hold rides from before you connected Strava. The app can add them from Strava's account export:

1. Request the download of your data on the Strava website (account settings). Only use the download: the same page can also delete your account.
2. Save the ZIP file on your phone and tap **Settings**, **Import & Health Connect**, then **Import Strava export**.
3. Check the preview, then save.

Only bike rides are imported (date, name, duration, distance, climb, calories). GPS tracks are not read. A ride that is also in Health Connect counts once, and importing again does not create duplicates. Everything stays on the phone. English and German exports are supported so far.

## Build

You need JDK 17 and the Android SDK (platform 36).

```sh
./gradlew :app:testDebugUnitTest           # logic tests
./gradlew :app:assembleRelease             # APK in app/build/outputs/apk/release/
./gradlew :app:connectedDebugAndroidTest   # test on an emulator, writes sample data to Health Connect
```

GitHub Actions runs all of them on every push of code. A `v*` tag publishes the APK as a pre-release.

## Plan

- Now: read rides (recorded with Strava, for example) and weight from Health Connect.
- Later: record rides in the app itself.

This is an independent fan project. It is not affiliated with or endorsed by Rockstar Games, Take-Two Interactive or Strava, and contains none of their assets.

## License

[MIT](LICENSE)
