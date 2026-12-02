# Escroll

Escroll is a Java Android browser using WebView. The package is `app.escroll.browser`, minimum SDK 26, compile SDK 35. Build with JDK 17+ and `./gradlew assembleDebug lintDebug`.

## Where to continue

- `BrowserActivity.java` contains the browser UI and navigation. The single-row header has Home and the address field. The flat, full-width bottom dock has Back, Forward, the tab counter, Google profile, the grid menu, and Reload.
- `NewsFeed.java` loads Ukrainian and World RSS feeds. `ReleaseUpdate.java` reads GitHub's latest release for OTA updates.
- Version `0.1.14` keeps the controls in place and makes the dock flat and full-width. Check GitHub Releases for the current OTA version. The dock still needs a phone smoke test.
- Google sign-in uses Credential Manager and the configured public Web Client ID. Version 0.1.13 displays Credential Manager failures and provider codes after account selection. Reproduce the reported sign-in problem on a device with Play Services and use the displayed code to diagnose it. The Android OAuth client uses package `app.escroll.browser` and the current debug certificate SHA-1 `1C:A0:4E:7C:54:A9:61:20:91:05:40:BE:08:B0:09:83:C9:87:2B:F0`.
- OTA looks for an APK in the GitHub release assets. The release workflow on `apk/v0.1.10` shows how the last APK was attached when the direct upload returned 401. For an in-place install, keep the same signing key and increment `versionCode`. Keep signing keys and OAuth client secrets out of Git.
