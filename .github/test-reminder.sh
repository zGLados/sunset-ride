#!/bin/sh
# Emulator test: the reminder appears, stays away during a pause and is planned again after a restart.
set -eu
app=io.github.zglados.sunsetride
apk=app/build/outputs/apk/debug/app-debug.apk
now=$(adb shell date +%s | tr -d '\r')
failed=0
# Reports what was found and goes on, so one run shows every problem
fail() {
    echo "FAILED: $1"
    failed=1
    echo "-- alarms"; adb shell dumpsys alarm | grep -n -A4 "$app" | head -40 || true
    echo "-- notifications"; adb shell dumpsys notification --noredact | grep -n -A3 "$app" | head -60 || true
    echo "-- saved state"; adb shell run-as $app cat shared_prefs/widget.xml || true
    echo "-- end"
}
# Pending alarms of this app only; lines about old alarms start differently
planned() { adb shell dumpsys alarm | grep -qE "^ *tag=\*walarm\*:$app\.REMIND"; }
shown() { adb shell dumpsys notification --noredact | grep -q "NotificationRecord.*pkg=$app"; }
wait_for() { i=0; while ! "$1"; do i=$((i + 1)); [ $i -lt "$2" ] || return 1; sleep 3; done; }
# state <hours since the last ride> <pauses>: saved state, then an update of the app, which plans the reminder
state() {
    cat > widget.xml <<XML
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <float name="points" value="60.0" />
    <long name="lastEnd" value="$((now - $1 * 3600))" />
    <string name="pauses">$2</string>
    <boolean name="reminder" value="true" />
    <int name="leadHours" value="12" />
    <int name="quietFrom" value="0" />
    <int name="quietTo" value="0" />
</map>
XML
    # Android may have restored goals from the backup test: use the standard 48-hour window
    adb shell run-as $app rm -f shared_prefs/goals.xml
    adb push widget.xml /data/local/tmp/widget.xml
    adb shell chmod 644 /data/local/tmp/widget.xml
    adb shell run-as $app cp /data/local/tmp/widget.xml shared_prefs/widget.xml
    adb install -r "$apk"
}

adb uninstall $app >/dev/null 2>&1 || true
adb install "$apk"
adb shell pm grant $app android.permission.POST_NOTIFICATIONS
adb shell am start -W -n $app/.MainActivity # a new app gets no broadcasts before its first start
sleep 8
adb shell input keyevent KEYCODE_HOME
sleep 2

state 30 "" # 42 hours left
wait_for planned 10 || fail "reminder was not planned"
if shown; then fail "reminder came too early"; fi

state 67 "$((now - 7200))-" # 5 hours left, but paused
sleep 15
if planned || shown; then fail "reminder in spite of a pause"; fi

state 67 "" # 5 hours left: due at once
wait_for shown 40 || fail "reminder did not appear"
if planned; then fail "a second reminder is planned for the same window"; fi

state 30 ""
wait_for planned 10 || fail "reminder was not planned before the restart"
adb reboot
adb wait-for-device
booted() { [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]; }
wait_for booted 60 || fail "emulator did not start again"
wait_for planned 40 || fail "reminder was lost in the restart"
[ $failed = 0 ] || exit 1
echo "PASSED: reminder appears once, not during a pause, and survives a restart"
