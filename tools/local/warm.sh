#!/bin/bash
# Gets the big Android jars and every library, asking again while Maven Central is rate limited.
cd "$(dirname "$0")"; D=${ROBO_DIR:-$HOME/.robo}; mkdir -p "$D"
B=https://repo1.maven.org/maven2/org/robolectric
get() { local f="$D/$(basename "$1")"; until [ -s "$f" ]; do curl -sf --retry 0 -o "$f.part" "$B/$1" && mv "$f.part" "$f" || sleep 6; done; echo "have $(basename "$1")"; }
get android-all/15-robolectric-12650502/android-all-15-robolectric-12650502.jar
for i in $(seq 1 80); do gradle -q resolveAll > /tmp/warm.log 2>&1 && echo READY && break; sleep 12; done; wait
