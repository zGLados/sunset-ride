#!/bin/sh
# The tests that run inside the app, and its screenshots
set -eu
./gradlew :app:connectedDebugAndroidTest || { adb logcat -d -t 20000 > logcat.txt; exit 1; }
mkdir -p screens
for s in home picture record recording rides distance consistency weight records goals settings data widget paused pause; do adb pull "/sdcard/Download/app-$s.png" screens/; done
