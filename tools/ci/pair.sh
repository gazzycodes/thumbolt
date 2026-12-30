#!/usr/bin/env bash
# The keyboard and LinkWand as people install them, with a pretend PC. Gathers the report and the pictures.
set -u
api=$1; out=ci-out; mkdir -p $out
adb wait-for-device; adb shell svc power stayon true; adb shell input keyevent 82
adb shell settings put global hide_error_dialogs 1; adb shell settings put secure anr_show_background 0; sleep 25; adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null 2>&1; adb shell input keyevent 3; sleep 4
adb install -r -g pair/keyboard.apk && adb install -r -g pair/test.apk && adb push pair/LinkWand.apk /data/local/tmp/linkwand.apk && adb push pair/Sidekick.apk /data/local/tmp/sidekick.apk && adb push pair/false.apk /data/local/tmp/false.apk || exit 1
adb forward tcp:47111 tcp:47111; adb logcat -c || true; adb logcat -G 8M || true
timeout 1500 adb shell am instrument -w com.urujlabs.thumbolt.pairtest/com.urujlabs.thumbolt.PairTest | tee $out/run.txt
adb logcat -d -b crash > $out/crash.txt || true; adb logcat -d | grep -E "E2E|AndroidRuntime|uruj|linkwand" | tail -500 > $out/log.txt || true
adb pull /sdcard/Android/data/com.urujlabs.thumbolt.pairtest/files/shots $out/ >/dev/null 2>&1 || true; cp /tmp/pc/log.txt $out/pc.txt || true
grep -q "ALL GOOD" $out/run.txt
