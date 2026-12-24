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

## Downloads (Universal Downloader)

Tested by machine:
- JVM: file-name cleaning, magnet hash (hex and base32), links, sizes, ETA, tab rules, saved records; the web-link
  engine against a local server (full file, resume with Range, server ignoring Range, redirect, 404, web page refused,
  name from header, cookie sent, stop, non-http links refused).
- Emulator (Android 14): the bar holds VIDEO, MUSIC, GAME, DOWNLOAD and ME, and Games still opens; a web link
  downloads and is saved to Download/Nova Player; a torrent file is read, its pieces are hash-checked and the file is
  saved; a magnet starts, pauses, resumes and cancels; a broken torrent file is refused; the browser has file access off;
  every tab of the list draws.

Not tested (needs a real phone and real peers): torrents with real seeders, speed numbers, background downloads with
the screen off, sign-in and CAPTCHA pages in the browser, notifications on each Android version.

Known limits: finished torrents are not seeded; blob/data links in the browser cannot be downloaded; before Android 10
files stay in the app's own Downloads folder; cleartext http links are allowed because direct http links were asked for.
