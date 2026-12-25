#!/bin/sh
# Emulator test: goals survive an update and, through Android's backup, a new install.
# The widget state (time of the last ride) and the ride database must not be in the backup.
set -eu
app=io.github.zglados.sunsetride
apk=app/build/outputs/apk/debug/app-debug.apk
prefs() { adb shell run-as $app cat "shared_prefs/$1.xml" 2>/dev/null || true; }
fail() { echo "FAILED: $1"; adb logcat -d -t 300 | grep -i backup || true; exit 1; }

adb uninstall $app >/dev/null 2>&1 || true
adb install "$apk"
# State as v0.0.1-test.4 left it: goals and progress in one file
cat > goals.xml <<'XML'
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <int name="km" value="90" />
    <int name="windowHours" value="72" />
    <int name="ridesPerWeek" value="3" />
    <float name="points" value="60.0" />
    <long name="lastEnd" value="1700000000" />
</map>
XML
adb push goals.xml /data/local/tmp/goals.xml
adb shell chmod 644 /data/local/tmp/goals.xml
adb shell run-as $app mkdir -p shared_prefs
adb shell run-as $app cp /data/local/tmp/goals.xml shared_prefs/goals.xml

adb install -r "$apk"
adb shell am start -W -n $app/.MainActivity
sleep 8
prefs goals | grep -q 'name="km" value="90"' || fail "goals lost in the update"
if prefs goals | grep -q lastEnd; then fail "last ride is still in the goals file"; fi
prefs widget | grep -q lastEnd || fail "widget state was not moved"
adb shell run-as $app ls databases | grep -q rides.db || fail "no ride database to test with"

adb shell bmgr enable true
adb shell bmgr transport com.android.localtransport/.LocalTransport
adb shell input keyevent KEYCODE_HOME
adb shell bmgr backupnow $app | tee backup.txt
grep -q "$app with result: Success" backup.txt || fail "backup did not run"
adb uninstall $app
adb install "$apk"
adb shell bmgr restore 1 $app || true
sleep 3
prefs goals | grep -q 'name="km" value="90"' || fail "goals were not restored"
if [ -n "$(prefs widget)" ]; then fail "widget state was in the backup"; fi
if adb shell run-as $app ls databases 2>/dev/null | grep -q rides.db; then fail "rides were in the backup"; fi
echo "PASSED: goals survive update and new install, nothing else is backed up"
