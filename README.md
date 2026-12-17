# Aurix Player

Android media player. APKs are under **Releases**.

## Features
Video player and playlists, music player, private vault, file manager, themes, coins and rewarded ads, games (2048),
settings, recycle bin, cleaner, audio extraction (M4A). Download manager and QR transfer were removed from scope.

Differences from the original specification: storage uses SharedPreferences (not Room/DataStore), there is one app
module, and there is no server-side reward validation.

## Build
GitHub Actions builds and tests on every push. Locally: JDK 17, Android SDK 35, Gradle 8.9, then
`gradle testDebugUnitTest assembleDebug`. Coin and ad values are in `Config.kt`.

## Permissions
| Permission | Why |
|---|---|
| READ_MEDIA_VIDEO, READ_MEDIA_AUDIO (13+), READ_EXTERNAL_STORAGE (12 and below) | list and play media |
| WRITE_EXTERNAL_STORAGE (10 and below) | rename and delete |
| POST_NOTIFICATIONS, FOREGROUND_SERVICE, FOREGROUND_SERVICE_MEDIA_PLAYBACK, WAKE_LOCK | background playback |
| INTERNET, ACCESS_NETWORK_STATE, AD_ID and related (added by the Google Mobile Ads SDK) | ads |
| USE_BIOMETRIC | fingerprint unlock |

The file manager uses the system folder picker and needs no all-files permission.

See [docs/TEST_REPORT.md](docs/TEST_REPORT.md) and [docs/SECURITY.md](docs/SECURITY.md).
