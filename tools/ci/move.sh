#!/usr/bin/env bash
# From My Keyboard to Thumbolt with the files people really have. Twice: from its last version, and from one too old to hand anything over.
set -u
api=$1; out=ci-out; mkdir -p $out; bad=0
adb wait-for-device; adb shell svc power stayon true; adb shell input keyevent 82
adb shell settings put global hide_error_dialogs 1; adb shell settings put secure anr_show_background 0; sleep 25; adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null 2>&1; adb shell input keyevent 3; sleep 4
adb install -r -g pair/test.apk && adb push pair/keyboard.apk /data/local/tmp/new.apk && adb push pair/old134.apk /data/local/tmp/old134.apk && adb push pair/old99.apk /data/local/tmp/old99.apk || exit 1
adb logcat -c || true; adb logcat -G 8M || true
for from in 134 99; do
  timeout 900 adb shell am instrument -w -e do move -e from $from com.urujlabs.thumbolt.pairtest/com.urujlabs.thumbolt.PairTest | tee $out/run-$from.txt; grep -q "ALL GOOD" $out/run-$from.txt || bad=1
  adb pull /sdcard/Android/data/com.urujlabs.thumbolt.pairtest/files/shots $out/from-$from >/dev/null 2>&1 || true; adb shell rm -rf /sdcard/Android/data/com.urujlabs.thumbolt.pairtest/files/shots
  adb uninstall com.uruj.keyboard >/dev/null 2>&1; adb uninstall com.urujlabs.thumbolt >/dev/null 2>&1; sleep 3
done
adb logcat -d -b crash > $out/crash.txt || true; adb logcat -d | grep -E "E2E|AndroidRuntime|uruj" | tail -500 > $out/log.txt || true
exit $bad
