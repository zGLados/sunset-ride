#!/bin/sh
# The tests that run inside the app, and its screenshots
set -eu
./gradlew :app:connectedDebugAndroidTest || { adb logcat -d -t 20000 > logcat.txt; exit 1; }
mkdir -p screens
for s in home picture record recording rides distance consistency weight records calories goals settings reminder data backup map widget-rest widget-open widget-missed widget-none widget-paused paused pause; do adb pull "/sdcard/Download/app-$s.png" screens/; done
