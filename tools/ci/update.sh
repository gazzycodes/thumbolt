#!/usr/bin/env bash
# The version people have now is lived with, then the new one goes in over it. Twice: with everything brought over from the earlier name before, and from a fresh 0.202.
set -u
api=$1; out=ci-out; mkdir -p $out; bad=0; T=com.urujlabs.thumbolt.pairtest/com.urujlabs.thumbolt.PairTest; K=com.urujlabs.thumbolt
adb wait-for-device; adb root >/dev/null 2>&1; sleep 4; adb wait-for-device; adb shell svc power stayon true; adb shell input keyevent 82
adb shell settings put global hide_error_dialogs 1; adb shell settings put secure anr_show_background 0; sleep 25; adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null 2>&1; adb shell input keyevent 3; sleep 4
adb install -r -g pair/test.apk && adb push pair/old202.apk /data/local/tmp/old202.apk && adb push pair/old134.apk /data/local/tmp/old134.apk || exit 1
adb logcat -c || true; adb logcat -G 8M || true
# What the app has on the disk: its settings, and the size and sum of each file.
state() { adb shell "cat /data/user_de/0/$K/shared_prefs/settings.xml" | tr -d '\r' | sort > $out/$1-settings.txt; adb shell "cd /data/data/$K && find files no_backup -type f | sort | xargs md5sum" | tr -d '\r' > $out/$1-files.txt; }
for from in 134 202; do
  timeout 600 adb shell am instrument -w -e do live -e from $from $T | tee $out/run-$from.txt; grep -q "ALL GOOD" $out/run-$from.txt || bad=1
  adb shell am force-stop $K.pairtest; state $from-before; adb install -r pair/keyboard.apk | tail -1 | tee -a $out/run-$from.txt; sleep 4; state $from-after
  { echo "- what the update did to the settings"; diff $out/$from-before-settings.txt $out/$from-after-settings.txt && echo "  ok    not one of them changed"; echo "- and to the files"; diff $out/$from-before-files.txt $out/$from-after-files.txt && echo "  ok    not one of them changed"; } | tee -a $out/run-$from.txt
  timeout 600 adb shell am instrument -w -e do after -e from $from $T | tee $out/then-$from.txt; grep -q "ALL GOOD" $out/then-$from.txt || bad=1
  adb pull /sdcard/Android/data/$K.pairtest/files/shots $out/from-$from >/dev/null 2>&1 || true; adb shell rm -rf /sdcard/Android/data/$K.pairtest/files/shots /sdcard/Download/keyboard-backup*.json
  adb shell locksettings clear --old 1379 >/dev/null 2>&1; adb uninstall com.uruj.keyboard >/dev/null 2>&1; adb uninstall $K >/dev/null 2>&1; sleep 3
done
adb logcat -d -b crash > $out/crash.txt || true; adb logcat -d | grep -E "E2E|AndroidRuntime|uruj|[Dd]ocuments" | tail -1500 > $out/log.txt || true
exit $bad
