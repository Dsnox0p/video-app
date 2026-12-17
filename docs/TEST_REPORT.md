# Testing report (17 Dec 2026)

## Automated, passing on GitHub Actions
JVM tests: time/size formatting, resume position, subtitle shifting, recent list, ad-free expiry and clock rollback,
2048 moves, vault encryption (round trip, seek, changed byte, truncated file, short source).

Android 14 emulator (19 tests): vault encrypt, read back and restore with real Keystore and MediaStore; PIN lockout;
coin ledger (earn, spend, tamper rejection); the main screens and settings pages open, a short clip opens in the player, audio is extracted from it
(with system animations off).

## Not tested yet - needs a real phone
Video playback and formats, gestures, subtitles, audio tracks, PiP, background playback, notification and lock screen,
equalizer, sleep timer, fingerprint, the system delete confirmation during vault move, interrupted vault move,
low storage, low memory, file manager actions, real ad loading and rewards, ad-free countdown, theme purchase from
the screen, animated themes, permissions on different Android versions.

## Known observation
An earlier single test that opened all screens one after another timed out on the emulator. After splitting it into
one test per screen all pass. The cause of that timeout is not confirmed.
