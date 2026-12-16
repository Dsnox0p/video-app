# Aurix Player

Android media player, built in stages. APKs are under **Releases**.

## Build
GitHub Actions builds the APK on every push. Locally: JDK 17, Android SDK 35, Gradle 8.9, then `gradle assembleDebug`.

## Permissions
- `READ_MEDIA_VIDEO` (Android 13+) / `READ_EXTERNAL_STORAGE`: list and play videos
- `WRITE_EXTERNAL_STORAGE` (Android 10 and below): rename and delete

## Stage status
Done in code, needs on-device testing: video library (thumbnails, search, sort, folders, history, rename, delete, share, info),
player (gestures, speed, audio track, external subtitles with sync, resume, PiP).

Not built yet: background audio, saved playlists, music, private vault, file manager, downloads, themes, coins, ads,
QR transfer, games.
