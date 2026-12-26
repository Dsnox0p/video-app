# Security limitations

## Vault
- Each video has its own AES-256-GCM key, wrapped with a key in Android Keystore. Names are encrypted. No thumbnails.
- PIN and fingerprint guard the screen; the Keystore key itself does not require authentication, so a rooted or
  compromised phone could use it.
- Forgotten PIN, uninstalling the app or clearing its data loses the vault videos permanently. No backup.
- Deleting the original uses normal Android deletion. It is not secure erasure, and cloud backups or a gallery's
  recycle bin may still hold copies.
- File sizes and the number of vault files are visible to someone with access to app storage.

## Coins and ads
- There is no server. The ledger is signed on the device, which stops simple editing but not a rooted phone or a
  modified APK. Clearing app data resets coins.
- Debug builds show no ads. Ads (InMobi) run only in release builds, and the owner can switch them off with the version tap in About.

## Before publishing
- Builds are debug builds signed with a test key kept in the GitHub Actions cache (builds up to 10 each had a
  different key, so they cannot be updated in place). The cache is removed after about 7 days without a build. If the cache is lost, a new APK
  cannot update the installed app, and uninstalling loses the vault. A permanent release key is required.
- A privacy policy and an InMobi account are required. Ads are not started in the EU, UK and Switzerland (no consent screen).
