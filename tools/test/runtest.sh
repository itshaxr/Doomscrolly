#!/bin/bash
# Linux only: starts a hidden screen, a sound card and the stand-in feed, runs the game test, records the sound.
# First time: bash gen.sh makes the videos. X=-Ptest=reels (or rough, stress) picks another test.
cd "$(dirname "$0")"
export XDG_RUNTIME_DIR=/tmp/xdg; mkdir -p $XDG_RUNTIME_DIR; chmod 700 $XDG_RUNTIME_DIR
unset _JAVA_OPTIONS
pgrep -x pulseaudio >/dev/null || (pulseaudio --daemonize=yes --exit-idle-time=-1 --system=false -n -L "module-native-protocol-unix" -L "module-null-sink sink_name=out" 2>/dev/null)
sleep 1; pactl set-default-sink out
pgrep Xvfb >/dev/null || (Xvfb :77 -screen 0 1920x1080x24 >/dev/null 2>&1 &)
export DISPLAY=:77
pgrep -f "http.server 8099" >/dev/null || (python3 -m http.server 8099 >/dev/null 2>&1 &)
sleep 1
rm -rf /tmp/shome; rm -f /tmp/rec.wav
date +%s%3N > /tmp/rec.start; parecord -d out.monitor --file-format=wav --rate=22050 --channels=1 /tmp/rec.wav & R=$!
cd ../..; timeout ${T:-500} ./gradlew --no-daemon runClientGameTest -x downloadAssets -Ppage="http://localhost:8099/$1" $X -Phome=/tmp/shome -PbrowserArgs="--no-sandbox --disable-gpu" > /tmp/t.log 2>&1
kill $R; sleep 1; pkill -f "user-data-dir=/tmp/shome"
grep -E "STEP|Doomscrolly|BUILD|Exception|went wrong" -A0 /tmp/t.log | cut -c1-420 | tail -60
ps aux | grep -c "[u]ser-data-dir=/tmp/shome"
