# Escroll

Escroll is a Java Android browser using WebView. The package is `app.escroll.browser`, minimum SDK 26, compile SDK 35. Build with JDK 17+ and `./gradlew assembleDebug lintDebug`.

## Where to continue

- `BrowserActivity.java` contains the browser UI and navigation. The single-row header has Home, the address field, the tab counter, and Google profile. The profile opens in a left drawer via the avatar or a header/edge swipe. The flat, full-width dock has Back, Forward, the grid button for a dock-anchored popup menu, and Reload.
- `NewsFeed.java` loads Ukrainian and World RSS feeds. Both feeds open articles in a dismissible bottom sheet that preserves the feed scroll position. `ReleaseUpdate.java` reads GitHub's latest release for OTA updates.
- Version `0.1.15` moves the tab counter and Google profile into the header. Check GitHub Releases for the current OTA version. The dock still needs a phone smoke test.
- Google sign-in uses Credential Manager and the configured public Web Client ID. Version 0.1.13 displays Credential Manager failures and provider codes after account selection. Reproduce the reported sign-in problem on a device with Play Services and use the displayed code to diagnose it. The Android OAuth client uses package `app.escroll.browser` and the current debug certificate SHA-1 `1C:A0:4E:7C:54:A9:61:20:91:05:40:BE:08:B0:09:83:C9:87:2B:F0`.
- OTA looks for an APK in the GitHub release assets. Since 0.1.16, Escroll checks on foreground entry at most once per hour when auto-download is enabled and queues new APKs with Android DownloadManager. Since 0.1.17, Escroll shows the check and download progress in-app, queues downloads immediately, and opens the Android installer from the Install button. Verify download progress and installation on a phone when the next version is published. The release workflow on `apk/v0.1.10` shows how the last APK was attached when the direct upload returned 401. For an in-place install, keep the same signing key and increment `versionCode`. Keep signing keys and OAuth client secrets out of Git.
