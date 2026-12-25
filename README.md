# Sunset Ride

Android app idea for cyclists: rides and body weight from Health Connect, shown with levels, progress rings and a workout window that runs out if you do not ride. The look is inspired by fitness apps on video game phones. Working title.

![Design prototype with sample data: overview, ride history and weight trend](docs/images/prototype.png)

*Design prototype with sample data, not the finished app.*

## Status

- **Prototype:** open [`prototype/index.html`](prototype/index.html) in a browser.
- **Test app:** lists the workouts and weigh-ins that can be read from Health Connect. Get the APK from the [releases](https://github.com/zGLados/sunset-ride/releases). It only reads data and has no internet permission.

## Import old rides from Strava

Health Connect may not hold rides from before you connected Strava. The test app can add them from Strava's account export:

1. Request the download of your data on the Strava website (account settings). Only use the download: the same page can also delete your account.
2. Save the ZIP file on your phone and tap **Import Strava export**.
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

1. Version 1 reads rides (recorded with Strava, for example) and weight from Health Connect.
2. Version 2 can record rides itself.

This is an independent fan project. It is not affiliated with or endorsed by Rockstar Games, Take-Two Interactive or Strava, and contains none of their assets.

## License

[MIT](LICENSE)
