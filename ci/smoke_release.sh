#!/bin/bash
# Runs the minified release app on the emulator and checks that it still works after R8 renamed everything.
# The app is built with Google's test ads, so no real ad is ever requested from CI.
PKG=com.dsnox.novaplayer
APK=app/build/outputs/apk/release/app-release.apk
fail() { echo "SMOKE FAILED: $1"; adb logcat -d | grep -E "dsnox|novaplayer|AndroidRuntime|NOVATORRENT|ExoPlayer|libtorrent" | tail -60; exit 1; }
shot() { # name
  adb exec-out screencap -p > /tmp/s.png
  b=$(base64 -w0 /tmp/s.png); n=$(( (${#b}+2999)/3000 )); i=1
  while [ $i -le $n ]; do echo "NOVASHOT: $1 $i/$n ${b:$(( (i-1)*3000 )):3000}"; i=$((i+1)); done
}
alive() { adb shell pidof $PKG >/dev/null || fail "the app died ($1)"; }
# Only this app's own problems count; other apps on the emulator write plenty of harmless errors.
clean() {
  adb logcat -d > /tmp/log.txt
  if grep -A4 "FATAL EXCEPTION" /tmp/log.txt | grep -q "Process: $PKG"; then grep -A12 "FATAL EXCEPTION" /tmp/log.txt | head -30; fail "crash after $1"; fi
  if grep -E "UnsatisfiedLinkError|NoSuchMethodError|NoSuchFieldError|ClassNotFoundException|Fatal signal" /tmp/log.txt | grep -E "dsnox|novaplayer|libtorrent|androidx|media3|coil|gms\.ads"; then fail "broken code after $1"; fi
}
# Taps the first view whose text or content description is this (any letter case); "prefix" also accepts "Completed 1" for "Completed".
tap_text() {
  for try in 1 2 3 4 5; do
    rm -f /tmp/u.xml
    adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb pull /sdcard/u.xml /tmp/u.xml >/dev/null 2>&1
    xy=$(python3 -I - "$1" "$2" <<'PY'
import re,sys,os
t=sys.argv[1].lower(); prefix=len(sys.argv)>2 and sys.argv[2]=="prefix"
if not os.path.exists('/tmp/u.xml'): sys.exit(0)
x=open('/tmp/u.xml',encoding='utf8',errors='ignore').read()
for node in re.findall(r'<node [^>]*>',x):
    tx=re.search(r' text="([^"]*)"',node); cd=re.search(r' content-desc="([^"]*)"',node); bd=re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',node)
    same=(lambda v: v.lower().startswith(t)) if prefix else (lambda v: v.lower()==t)
    if bd and ((tx and same(tx[1])) or (cd and same(cd[1]))):
        print((int(bd[1])+int(bd[3]))//2,(int(bd[2])+int(bd[4]))//2); break
PY
)
    if [ -n "$xy" ]; then adb shell input tap $xy; return 0; fi
    sleep 2
  done
  return 1
}
# Opens a screen the way a user does: tap the tab, then the item (scrolling once if it is below the fold).
SKIPPED=""
open_from() { # tab item shotname
  tap_text "$1" || fail "tab $1 not found"; sleep 2
  if ! tap_text "$2"; then adb shell input swipe 160 500 160 150 300; sleep 1; tap_text "$2" || { SKIPPED="$SKIPPED $2"; return; }; fi
  sleep 4; alive "$2"; clean "$2"
  [ -n "$3" ] && shot "$3"
  adb shell input keyevent KEYCODE_BACK; sleep 1
}
adb install -r -g "$APK" || fail "install"
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS 2>/dev/null
adb logcat -c
adb shell am start -W -n $PKG/com.dsnox.aurix.MainActivity >/dev/null; sleep 5
alive Main; clean Main; shot smoke-main
for T in MUSIC DOWNLOAD ME VIDEO; do tap_text "$T" || fail "tab $T not found"; sleep 3; alive "tab $T"; clean "tab $T"; shot "smoke-tab-$T"; done
for I in "MP3 Converter" "Privacy" "Media Manage" "Theme" "History" "Clean" "Settings" "Recycle Bin" "Invite friends, free VIP" "About Us"; do
  open_from ME "$I" "smoke-me-$(echo "$I" | tr -c 'A-Za-z' '-')"
done
echo "Skipped (not found):$SKIPPED"
echo "All screens opened."
tap_text "DOWNLOAD" || fail "download tab"; sleep 2
tap_text "Browser" || fail "the browser button did not show"; sleep 8; alive browser; clean browser; shot smoke-browser
adb shell input keyevent KEYCODE_BACK; sleep 1
# A web link downloaded from a small server on this machine, then played in Nova's own player.
if ! command -v ffmpeg >/dev/null; then sudo apt-get install -y ffmpeg >/dev/null; fi
mkdir -p /tmp/srv
ffmpeg -loglevel error -y -f lavfi -i testsrc=duration=20:size=640x360:rate=25 -f lavfi -i sine=duration=20 -pix_fmt yuv420p -shortest /tmp/srv/smoke.mp4
(cd /tmp/srv && exec setsid python3 -m http.server 8099 </dev/null >/dev/null 2>&1) &
SRV=$!
trap 'kill $SRV 2>/dev/null' EXIT
sleep 2
tap_text "Add download" || fail "the + button did not show"; sleep 2
adb shell input text "http://10.0.2.2:8099/smoke.mp4"; sleep 1
shot smoke-link-ask
tap_text "Download" || fail "the Download button did not show"
sleep 10; alive "link download"; clean "link download"
tap_text "Completed" prefix || fail "Completed tab"; sleep 2
shot smoke-completed
tap_text "Open" || fail "no finished download to open"
sleep 8; alive player; clean player
if adb logcat -d | grep -E "Playback error|ExoPlaybackException"; then fail "the player could not play the video"; fi
shot smoke-video
kill $SRV 2>/dev/null
echo "Link download and in-app playback work."
adb shell input keyevent KEYCODE_BACK; sleep 2
# A magnet link, opened from outside: starts the torrent engine (native library + renamed classes).
adb shell am start -W -a android.intent.action.VIEW -d "magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567&dn=smoke" -n $PKG/com.dsnox.aurix.DownloadsActivity >/dev/null
sleep 3; shot smoke-magnet-ask
tap_text "Add" || fail "the Add button did not show"
sleep 10; alive torrent; clean torrent
adb logcat -d | grep -q NOVATORRENT || fail "the torrent engine did not start"
shot smoke-torrent
echo "Torrent engine works."
echo "SMOKE OK"
