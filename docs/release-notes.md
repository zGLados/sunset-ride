- **Automatic goals:** goals now follow your rides of the last 8 weeks and change on Mondays only. Without enough rides the standard goals count. If you have changed your goals before, they stay; tap **Use automatic goals** under **Goals & widget** to switch.
- **Settings:** import and Health Connect moved to their own menu.
- **Test data:** share or save a ZIP file that helps to find errors, with a new log of recordings (GPS, screen, battery), background work and crashes. GPS tracks are only in it if you switch them on. Nothing is sent by itself.
- **Better calorie estimate:** with at least 3 outdoor rides that came with calories, the estimate is adjusted to them. The first version was too high for some riders.

**Since `v0.0.1-test.9`:**

- **Estimated calories:** outdoor rides that come without calories get an estimate from your weight, the distance and the ride time, marked with "ca.". Needs at least one weigh-in in Health Connect.
- **Better suggestion for commuters:** the suggested workout window only looks at breaks longer than the rest. Two rides a day no longer lead to a window that is too short for a weekend.
- **Ride time is rounded** to the nearest minute instead of cutting off the seconds, for recorded and imported rides.

**Since `v0.0.1-test.8`:**

- **Profile picture:** tap the picture at the top right to choose your own. A small copy stays on the phone.

**Since `v0.0.1-test.7`:**

- **Record rides:** tap **Record a ride** and **Start**. The app shows speed, distance, ride time without stops and climb, also with the screen off. Please let Strava run as well for now: a ride recorded by both counts once. If Android stops the app during a ride, you get a message; tap it to go on.
- **15 minutes a day:** short rides of the same day are added up. Riding there and back for 9 minutes each now completes the workout.
- **Stops do not count:** Health Connect only knows the start and the end of a ride. If the riding time is not known, at most the time the distance takes at 12 km/h counts. The ride list shows both. Rides matched with an imported Strava export use Strava's moving time.
- Your level, records and badges are worked out again with these rules, so they can change a little.

**New permissions:** precise location, asked when you start the first recording and only used while one runs, plus what Android needs to keep a recording alive. Tracks stay on the phone and are not backed up. Still no internet access.

**Install:** open `sunset-ride-test.apk`. It installs over `v0.0.1-test.3` and newer and keeps your goals and imported rides. Needs Android 9 or newer with Health Connect.
