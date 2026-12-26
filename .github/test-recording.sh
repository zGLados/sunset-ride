#!/bin/bash
# Emulator test: a recording goes on with the screen off, and survives when Android kills the app.
# Needs an emulator image with root (google_apis). Positions come from the emulator's own GPS.
set -eu
app=io.github.zglados.sunsetride
apk=app/build/outputs/apk/debug/app-debug.apk
fail() {
    echo "FAILED: $1"
    adb logcat -d -t 400 | grep -E "RecordingService|ActivityManager.*$app|AndroidRuntime" | tail -40 || true
    adb shell dumpsys notification --noredact | grep -A6 "NotificationRecord.*pkg=$app" | head -40 || true
    exit 1
}
sql() { adb shell "sqlite3 /data/data/$app/databases/rides.db \"$1\"" | tr -d '\r'; }
points() { sql "SELECT COUNT(*) FROM track_points"; }
# By id: 2 is the running recording, 3 the message that it was interrupted
notified() { adb shell dumpsys notification --noredact | grep -qE "NotificationRecord.*pkg=$app .* id=$1 "; }
wait_for() { i=0; while ! "$@"; do i=$((i + 1)); [ $i -lt 20 ] || return 1; sleep 1; done; }
# About 6 metres a second to the north
north=25770000
ride() {
    for _ in $(seq "$1"); do
        north=$((north + 54))
        adb emu geo fix -80.19 "${north:0:2}.${north:2}" 10 8 12 >/dev/null
        sleep 1
    done
}
start() { adb shell am start-foreground-service -n $app/.RecordingService -a $app.RECORD >/dev/null; }

adb root >/dev/null
sleep 2
adb wait-for-device
adb uninstall $app >/dev/null 2>&1 || true
adb install "$apk" >/dev/null
for p in ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION POST_NOTIFICATIONS; do adb shell pm grant $app android.permission.$p; done
adb shell am start -W -n $app/.MainActivity >/dev/null
sleep 3
start
ride 12
wait_for notified 2 || fail "no notification"
before=$(points)
[ "$before" -ge 5 ] || fail "only $before positions saved"

adb shell input keyevent KEYCODE_SLEEP
ride 15
dark=$(points)
[ "$dark" -ge $((before + 9)) ] || fail "stopped with the screen off: $before, then $dark positions"

adb shell "kill -9 \$(pidof $app)"
wait_for notified 3 || fail "no message after the kill"
if notified 2; then fail "it claims to record, but Android gives a restarted service no positions"; fi
[ "$(sql 'SELECT COUNT(*) FROM recordings WHERE endMillis IS NULL')" = 1 ] || fail "the recording is lost"
killed=$(points)
[ "$killed" -ge "$dark" ] || fail "saved positions are lost"

adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
# The same as a tap on the message
adb shell am start -W -n $app/.MainActivity -a $app.GO_ON >/dev/null
sleep 3
notified 2 || fail "the tap does not go on"
if notified 3; then fail "the message stays"; fi
adb shell input keyevent KEYCODE_HOME # must go on in the background too
ride 12
[ "$(points)" -ge $((killed + 5)) ] || fail "does not go on after the kill"
[ "$(sql 'SELECT COUNT(*) FROM recordings')" = 1 ] || fail "a second recording was started"
adb shell am start-foreground-service -n $app/.RecordingService -a $app.FINISH >/dev/null
sleep 3
meters=$(sql 'SELECT CAST(meters AS INTEGER) FROM recordings WHERE endMillis IS NOT NULL')
{ [ "${meters:-0}" -ge 170 ] && [ "$meters" -le 420 ]; } || fail "wrong distance: ${meters:-nothing} m"
if notified 2; then fail "the notification stays after the end"; fi
echo "PASSED: $meters m recorded with the screen off and across a killed app"
