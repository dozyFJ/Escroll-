# Escroll

Escroll is a Java Android browser using WebView. The package is `app.escroll.browser`, minimum SDK 26, compile SDK 35. Build with JDK 17+ and `./gradlew assembleDebug lintDebug`.

## Where to continue

- `BrowserActivity.java` contains the browser UI and navigation. The header has Home, the address field, Back, Forward, the tab counter, and Reload. The counter opens the tab dialog, including New tab. Below 420 dp, the four navigation actions wrap into a second header row. The full-width flat dock has the Google profile and the grid menu.
- `NewsFeed.java` loads Ukrainian and World RSS feeds. `ReleaseUpdate.java` reads GitHub's latest release for OTA updates.
- The latest published OTA when this note was written is `v0.1.10`. Source for `0.1.11` contains the new header layout. UI behavior on a phone still needs a smoke test, including the header at narrow and wide widths.
- Google sign-in uses Credential Manager and the configured public Web Client ID. Test Google sign-in and local profile creation on a device with Play Services. The Android OAuth client uses package `app.escroll.browser` and the current debug certificate SHA-1 `1C:A0:4E:7C:54:A9:61:20:91:05:40:BE:08:B0:09:83:C9:87:2B:F0`.
- OTA looks for an APK in the GitHub release assets. The release workflow on `apk/v0.1.10` shows how the last APK was attached when the direct upload returned 401. For an in-place install, keep the same signing key and increment `versionCode`. Keep signing keys and OAuth client secrets out of Git.
