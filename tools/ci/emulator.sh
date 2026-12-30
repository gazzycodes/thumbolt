#!/usr/bin/env bash
# Installs the finished build on the emulator, runs the whole test, and gathers pictures and the report.
set -u
api=$1; out=ci-out; mkdir -p $out
adb wait-for-device; adb shell settings put global window_animation_scale 1; adb shell svc power stayon true; adb shell input keyevent 82
# A slow machine makes the phone's own apps time out while it starts; their boxes would cover the test.
adb shell settings put global hide_error_dialogs 1; adb shell settings put secure anr_show_background 0; sleep 25; adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null 2>&1; adb shell input keyevent 3; sleep 5
adb install -r -g app/build/outputs/apk/release/app-release.apk && adb install -r -g app/build/outputs/apk/androidTest/release/app-release-androidTest.apk || exit 1
for f in wand kick moved; do adb push app/build/outputs/apk/stand/$f.apk /data/local/tmp/$f.apk; done
# A page with a box for the browser, served from here. The browser would greet a new user first.
mkdir -p /tmp/page; echo "<html><body style='font-size:40px'><textarea id=t rows=5 style='width:95%;font-size:40px'></textarea></body></html>" > /tmp/page/index.html; python3 -m http.server -d /tmp/page 8123 </dev/null >/dev/null 2>&1 & page=$!; trap 'kill $page' EXIT; adb reverse tcp:8123 tcp:8123
adb shell 'echo "chrome --disable-fre --no-default-browser-check --no-first-run" > /data/local/tmp/chrome-command-line'; adb shell am set-debug-app --persistent com.android.chrome
adb logcat -c || true; adb logcat -G 8M || true
# Should the whole phone go down, its own log goes with it. So one is kept here as well.
boots() { adb shell cat /proc/sys/kernel/random/boot_id | tr -d '\r'; }; zyg() { adb shell getprop ro.runtime.firstboot | tr -d '\r'; }; b0=$(boots); z0=$(zyg)
adb logcat -v time > /tmp/all.txt 2>/dev/null & logs=$!; trap 'kill $page $logs' EXIT
timeout 2300 adb shell am instrument -w ${ONLY:+-e only "'$ONLY'"} ${PART:+-e part $PART} com.urujlabs.thumbolt.test/com.urujlabs.thumbolt.E2e | tee $out/run.txt
grep -qE "ALL GOOD|PROBLEMS" $out/run.txt || { echo "  the test stopped halfway: phone $b0 then $(boots), system $z0 then $(zyg)" | tee -a $out/run.txt; tail -3000 /tmp/all.txt > $out/stopped.txt; adb shell dmesg 2>/dev/null | tail -60 >> $out/stopped.txt; }
if [ -z "${PART:-}" ] || [ "${PART:-}" = 2 ]; then
  # Can anything on our side bring another keyboard back? The process dies, the app is updated, the phone restarts its screen, the app is stopped by force.
  now() { adb shell settings get secure default_input_method | tr -d '\r'; }; me=com.urujlabs.thumbolt/.ime.KeyboardService; adb shell ime enable $me >/dev/null; adb shell ime set $me >/dev/null; sleep 2
  { echo "- does it stay the keyboard"; echo "  at first: $(now)"
    adb shell am force-stop com.urujlabs.thumbolt.test; adb shell input keyevent 3; sleep 2 # Android 16 still takes the keyboard of the ended test for shown.
    adb shell am start -n com.urujlabs.thumbolt.test/com.urujlabs.thumbolt.FieldActivity >/dev/null 2>&1; sleep 4; adb root >/dev/null 2>&1; sleep 3; adb wait-for-device; wh=$(adb shell wm size | grep -oE "[0-9]+x[0-9]+" | tail -1); w=${wh%x*}; hh=${wh#*x}; adb shell input tap $((w / 2)) $((hh * 9 / 100)); sleep 3; for x in 15 35 55 75 25 45 65; do adb shell input tap $((w * x / 100)) $((hh * 72 / 100)); done; sleep 4; mkdir -p $out/shots; adb exec-out screencap -p > $out/shots/killed.png; adb shell 'kill -9 $(pidof com.urujlabs.thumbolt)'; sleep 5; echo "  what was being typed when its process died: $(adb shell 'cat /data/data/com.urujlabs.thumbolt/files/kept/now.txt /data/data/com.urujlabs.thumbolt/files/kept/drafts.txt' | tr -d '\r' | grep -o '"t":"[^"]*"' | head -3 | tr '\n' ' ')"; for n in 1 2 3; do adb shell 'kill -9 $(pidof com.urujlabs.thumbolt)'; sleep 4; done; echo "  after its process died three times: $(now), running again: $(adb shell pidof com.urujlabs.thumbolt | tr -d '\r')"
    adb install -r -g app/build/outputs/apk/release/app-release.apk >/dev/null 2>&1; sleep 5; echo "  after an update: $(now)"
    adb shell am kill com.urujlabs.thumbolt; sleep 2; echo "  after Android cleaned up memory: $(now)"
    adb shell am force-stop com.urujlabs.thumbolt; sleep 4; echo "  after a forced stop: $(now)"; } | tee -a $out/run.txt
fi
adb logcat -d -b crash > $out/crash.txt || true
adb logcat -d | grep -E "E2E|ActivityTaskManager|InputDispatcher|onConfig|wm_|AndroidRuntime|InputMethod|uruj|Inline|Autofill|ExtServices|Biometric|credential" | (if [ -n "${ONLY:-}" ]; then cat; else tail -400; fi) > $out/log.txt || true
adb pull /sdcard/Android/data/com.urujlabs.thumbolt/files/shots $out/ >/dev/null 2>&1 || true
grep -q "ALL GOOD" $out/run.txt
