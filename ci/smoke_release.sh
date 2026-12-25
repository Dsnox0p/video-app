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
tap_text() { # text -> taps the first view with this text
  adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb pull /sdcard/u.xml /tmp/u.xml >/dev/null 2>&1
  xy=$(python3 -I - "$1" <<'PY'
import re,sys
t=sys.argv[1]; x=open('/tmp/u.xml',encoding='utf8',errors='ignore').read()
for m in re.finditer(r'text="([^"]*)"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',x):
    if m[1]==t:
        print((int(m[2])+int(m[4]))//2,(int(m[3])+int(m[5]))//2); break
PY
)
  [ -n "$xy" ] && adb shell input tap $xy
}
adb install -r -g "$APK" || fail "install"
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS 2>/dev/null
adb logcat -c
for A in MainActivity MusicActivity DownloadsActivity MeActivity SettingsActivity ThemesActivity CoinsActivity FilesActivity HistoryActivity VaultActivity CleanActivity InviteActivity PrivacyActivity BrowserActivity; do
  adb shell am start -W -n $PKG/com.dsnox.aurix.$A >/dev/null
  sleep 4
  alive $A; clean $A
  case $A in MainActivity|DownloadsActivity|MeActivity|SettingsActivity|BrowserActivity) shot "smoke-$A";; esac
  adb shell input keyevent KEYCODE_BACK; sleep 1
done
echo "All screens opened."
# A magnet link, opened from outside: starts the torrent engine (native library + renamed classes).
adb shell am start -W -a android.intent.action.VIEW -d "magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567&dn=smoke" -n $PKG/com.dsnox.aurix.DownloadsActivity >/dev/null
sleep 3; shot smoke-magnet-ask
tap_text "Add" || fail "the Add button did not show"
sleep 10; alive torrent; clean torrent
adb logcat -d | grep -q NOVATORRENT || fail "the torrent engine did not start"
shot smoke-torrent
echo "Torrent engine works."
# A video, played in Nova's own player.
if ! command -v ffmpeg >/dev/null; then sudo apt-get install -y ffmpeg >/dev/null; fi
ffmpeg -loglevel error -y -f lavfi -i testsrc=duration=20:size=640x360:rate=25 -f lavfi -i sine=duration=20 -pix_fmt yuv420p -shortest /tmp/smoke.mp4
adb push /tmp/smoke.mp4 /sdcard/Movies/smoke.mp4 >/dev/null
adb shell am start -W -n $PKG/com.dsnox.aurix.PlayerActivity -d file:///sdcard/Movies/smoke.mp4 -t video/mp4 >/dev/null
sleep 8; alive player; clean player
if adb logcat -d | grep -E "Playback error|ExoPlaybackException"; then fail "the player could not play the video"; fi
shot smoke-video
echo "Video plays."
echo "SMOKE OK"
