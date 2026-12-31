#!/usr/bin/env bash
# Walks through the app on a virtual phone, one picture per screen, into out/.
cd "$(dirname "$0")"; mkdir -p out; P=com.ymplayer.mobile
adb install -r -t -g ../../app/build/outputs/apk/debug/app-debug.apk
adb logcat -c; adb shell settings put secure immersive_mode_confirmations confirmed; adb shell settings put system accelerometer_rotation 0
D=$(adb shell wm density | grep -o '[0-9]*' | tail -1); echo "density $D $(adb shell wm size)"
px() { echo $(( $1 * D / 160 )); }
shot() { adb exec-out screencap -p > "out/$1.png"; echo "shot $1"; }
tap() { adb shell input tap $(px $1) $(px $2); sleep "${3:-1}"; }          # in dp
hold() { adb shell input swipe $(px $1) $(px $2) $(px $1) $(px $2) 900; sleep 2; }
drag() { adb shell input swipe $(px $1) $(px $2) $(px $3) $(px $4) "${5:-350}"; sleep 2; }
on() { # tap the thing with this text
  adb shell uiautomator dump /data/local/tmp/u.xml >/dev/null 2>&1; adb pull /data/local/tmp/u.xml u.xml >/dev/null 2>&1
  xy=$(python3 -c '
import re,sys
s=open("u.xml").read(); m=[x for x in re.findall(r"text=\"([^\"]*)\"[^>]*bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]\"",s) if x[0].startswith(sys.argv[1])]
x=m[int(sys.argv[2])]; print((int(x[1])+int(x[3]))//2,(int(x[2])+int(x[4]))//2)' "$1" "${2:-0}") && adb shell input $([ -n "$3" ] && echo "swipe $xy $xy 900" || echo "tap $xy") || echo "no '$1'"; sleep 2; }
seed() { adb shell am force-stop $P; adb push "$1.xml" /data/local/tmp/x.xml >/dev/null; adb shell chmod 644 /data/local/tmp/x.xml
  adb shell "run-as $P sh -c 'mkdir -p shared_prefs; cp /data/local/tmp/x.xml shared_prefs/xtream.xml; echo \"<map><boolean name=\\\"asked\\\" value=\\\"true\\\" /></map>\" > shared_prefs/coach.xml'"; }
go() { adb shell am force-stop $P; adb shell "am start -W -n $P/.$1 $2" >/dev/null; sleep "${3:-7}"; }
movie() { go MovieActivity "--es item '{\"type\":\"movie\",\"id\":\"$1\",\"name\":\"$2\",\"ext\":\"mp4\",\"icon\":\"http://10.0.2.2:8090/art/poster/$1.svg\"}'"; }
series() { go SeriesActivity "--es series '{\"type\":\"series\",\"id\":\"$1\",\"name\":\"$2\",\"icon\":\"http://10.0.2.2:8090/art/poster/$1.svg\"}'"; }
B=4

seed dark; go MainActivity "" 14; shot 01-home
series 8007 "Gangs of London"; sleep 3; shot 02-gangs; drag 200 700 200 100; shot 03-gangs-eps; series 8002 "Northern Voyage"; drag 200 700 200 100; shot 04-own
series 8004 "Near the End"; on "▶"; sleep 5; tap 200 110 0.6; shot 05-player
adb logcat -d -v time | grep -E "E/AndroidRuntime|FATAL" > out/crashes.txt; adb shell "run-as $P cat files/last_crash.txt" > out/last_crash.txt 2>&1
cat out/crashes.txt | head -60; exit 0
