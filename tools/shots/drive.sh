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

go LoginActivity "" 6; shot 00-login
seed dark; go MainActivity "" 14; shot 01-home; sleep 6; shot 02-home-new
hold 100 250; shot 03-options; adb shell input keyevent $B; sleep 1
drag 200 700 200 200; shot 04-home-down; drag 200 700 200 100; shot 05-home-down2; drag 200 700 200 100; drag 200 700 200 100; shot 06-home-end
on "Live TV"; sleep 4; shot 10-live; on "Favourite Chan"; sleep 1; shot 11-categories; drag 300 620 80 620; shot 12-swiped; adb shell input motionevent DOWN $(px 350) $(px 620); for x in 320 280 240 200; do adb shell input motionevent MOVE $(px $x) $(px 620); done; shot 12-swiping; adb shell input motionevent UP $(px 200) $(px 620); sleep 1; adb shell input keyevent $B; sleep 1; tap 385 60 3; shot 13-guide; tap 385 60 2
on "Movies"; sleep 4; shot 14-movies; on "Series"; sleep 4; shot 15-series; on "Downloads"; sleep 2; shot 16-downloads
on "Search" 0; sleep 3; shot 20-search; adb shell input text gold; sleep 0.6; shot 21-gold; sleep 3; shot 22-gold; adb shell input keyevent 66; sleep 2; shot 23-nokeys; on "Movies"; sleep 3; shot 24-chip
movie 5003 "Electric Legacy Rising (2006)"; shot 30-movie; drag 200 700 200 300; shot 31-movie-down
series 8002 "Northern Voyage"; shot 32-series; drag 200 700 200 100; shot 33-episodes
series 8006 "New one"; drag 200 700 200 60; drag 200 700 200 60; shot 34-new-episode
movie 5003 "Electric Legacy Rising (2006)"; on "▶"; sleep 7; tap 200 110 0.6; shot 40-player; on "Settings"; sleep 2; shot 40b-tracks; adb shell input keyevent 4; sleep 1; adb shell input keyevent 4; sleep 2
go MainActivity "" 9; tap 420 60 0; on "Live TV"; tap 200 170 1; sleep 7; tap 200 110 0.6; shot 43-player-live; on "Channels"; shot 44-player-channels
series 8004 "Near the End"; on "▶"; sleep 4; tap 200 110 0.6; shot 41-player-ep; for n in 1 2 3 4 5 6 7 8 9 10 11 12 13 14; do shot 42-near-$n; sleep 1.2; done
go SettingsActivity "" 5; shot 50-settings; for n in 1 2 3 4; do drag 200 760 200 160 600; shot 5$n-settings; done
seed light; go MainActivity "" 14; shot 60-light-home; hold 100 250; shot 61-light-options; adb shell input keyevent $B; sleep 1; on "Live TV"; sleep 3; shot 62-light-live; on "Search" 1; sleep 3; adb shell input text gold; sleep 3; adb shell input keyevent 66; sleep 1; shot 63-light-search
go SettingsActivity "" 5; shot 64-light-settings; movie 5003 "Electric Legacy Rising (2006)"; shot 65-light-movie; on "▶"; sleep 7; tap 200 110 0.6; shot 66-light-player
adb logcat -d -v time | grep -E "E/AndroidRuntime|FATAL" > out/crashes.txt; adb shell "run-as $P cat files/last_crash.txt" > out/last_crash.txt 2>&1
cat out/crashes.txt | head -60; exit 0
