#!/usr/bin/env bash
set -x
URL='https://www.rmit.edu.au/about/schools-colleges/media-and-communication/industry/sans-ai'
mkdir -p out
adb shell settings put global window_animation_scale 0
adb shell wm size > out/wm.txt
adb logcat -v time > out/logcat.txt &

dismiss() {
  for i in $(seq 1 "$1"); do
    adb exec-out uiautomator dump /dev/tty 2>/dev/null > out/ui.xml || true
    b=$(python3 - <<'PY'
import re
x=open('out/ui.xml',errors='ignore').read()
for m in re.finditer(r'<node [^>]*>', x):
    n=m.group(0)
    t=(re.search(r' text="([^"]*)"',n) or [None,''])[1]+'|'+(re.search(r'content-desc="([^"]*)"',n) or [None,''])[1]
    if re.search(r'^(Skip|Not now|No thanks|Got it|Continue|Accept|Allow|Start browsing|Done|Close|Maybe later|NOT NOW|SKIP|Accept all|OK)\b', t.split('|')[0]) or re.search(r'^(Skip|Close)', t.split('|')[1]):
        b=re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',n)
        if b:
            x0,y0,x1,y1=map(int,b.groups()); print((x0+x1)//2,(y0+y1)//2, t); break
PY
)
    [ -z "$b" ] && { sleep 2; continue; }
    echo "tap $b" >> out/taps.txt
    adb shell input tap $(echo "$b" | cut -d' ' -f1-2)
    sleep 2
  done
}

capture() {
  name=$1 pkg=$2
  adb shell am start -a android.intent.action.VIEW -d "https://example.com/" -p "$pkg"
  sleep 10
  dismiss 6
  adb shell am start -a android.intent.action.VIEW -d "https://example.com/" -p "$pkg"
  sleep 10
  adb exec-out screencap -p > "out/$name-example.png"
  adb shell am start -a android.intent.action.VIEW -d "$URL" -p "$pkg"
  for t in 10 20 30 40; do sleep 10; adb exec-out screencap -p > "out/$name-load$t.png"; done
  dismiss 2
  adb exec-out screencap -p > "out/$name-top.png"
  adb shell screenrecord --time-limit 20 --bit-rate 8000000 "/sdcard/$name-top.mp4" &
  sleep 21; wait
  adb pull "/sdcard/$name-top.mp4" out/
  for y in 1 2 3; do
    adb shell input swipe 540 1900 540 900 600
    sleep 3
    adb exec-out screencap -p > "out/$name-scroll$y.png"
  done
  adb shell screenrecord --time-limit 25 --bit-rate 8000000 "/sdcard/$name-gif.mp4" &
  sleep 3; adb shell input swipe 540 1700 540 1100 800; sleep 6; adb shell input swipe 540 1700 540 1100 800; sleep 6; adb shell input swipe 540 1100 540 1700 800
  sleep 12; wait
  adb pull "/sdcard/$name-gif.mp4" out/
  adb shell am force-stop "$pkg"
}

adb install -r -g apks/CandyBrowser-v0.49.0-release.apk || adb install -r apks/CandyBrowser-v0.49.0-release.apk
adb shell pm list packages | grep -i -e sk2andy -e firefox > out/packages.txt
capture candy dev.sk2andy.materialbrowser
adb install -r -g apks/fenix.apk
capture fenix org.mozilla.firefox
ls -la out
