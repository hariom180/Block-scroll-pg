# Shorts Blocker

An Android app that adds friction to short-form video. When it sees YouTube Shorts, Instagram Reels or Snapchat Spotlight, it covers the screen with an overlay. You can get past it, but only slowly and with a written reason.

The password is not security. It only makes bypassing a conscious, slightly annoying decision.

---

## Features

- **Blocking**: detects YouTube Shorts, Instagram Reels and Snapchat Spotlight (each app can be switched on or off).
- **Unlock friction**:
  - The password must be typed. Pasting is blocked.
  - A countdown comes before each unlock: 15, 30, 60, then 120 seconds.
  - Every bypass requires a reason of at least 3 words. The last 7 days of reasons are shown on the Home screen.
  - A daily bypass limit (default 5, adjustable 1 to 10). After that, the unlock option is hidden for the day.
  - The grace period after an unlock halves with each bypass in a day, down to a 30 second minimum.
- **Swipe limit** (optional): after N swipes (default 5, adjustable 3 to 10) in Shorts, the overlay returns even if a grace period is still running.
- **Night Mode** (optional): between set hours (default 23:00 to 06:00) Strict Mode is forced. Allowances and grace periods are ignored.
- **Strict Mode**: instead of the overlay, the app sends you Back out of the feed.
- **Session cooldowns**: how long you may watch before the overlay returns.
- **Stealth Mode**: hides the app's name and description inside its own screens. It does **not** hide the launcher icon.
- **Onboarding**: explains the Accessibility, overlay, battery and notification permissions and sends you to the right settings page.
- **Detection Tools** (Developer Settings): see "If Shorts are not caught" below.

## Tech stack

| Component | Technology |
| :--- | :--- |
| Language | Kotlin |
| UI | Jetpack Compose, Material 3 |
| Detection and blocking | `AccessibilityService`, `WindowManager` overlay |
| Storage | `SharedPreferences` (no ViewModel, DataStore or database) |
| Networking | OkHttp and Retrofit (update check and feedback only) |
| Build | Gradle (Kotlin DSL) |

The main code is in `app/src/main/java/com/example/`:
`ShortsBlockerService.kt` (detection and overlay), `MainActivity.kt` (Home and Settings), `SystemSettingsScreen.kt` (system settings, updates, feedback), `BypassLog.kt` and `FrictionRules.kt` (friction rules), `DetectionRules.kt` (view-ID rules and report).

## Getting started

Requirements: Android Studio, and a device or emulator on Android 8.0 (API 26) or newer.

```bash
git clone https://github.com/hariom180/Block-scroll-pg.git
```

Open the folder in Android Studio, let Gradle sync, and run the `debug` build. Debug builds work on a fresh clone and use the standard Android debug key if `debug.keystore` is missing.

**Release builds** need these environment variables: `KEYSTORE_PATH` (optional, default `my-upload-key.jks` in the project root), `STORE_PASSWORD` and `KEY_PASSWORD`. The key alias is `upload`.

**Feedback** is sent to Telegram. It only works in builds where `TELEGRAM_BOT_TOKEN`, `TELEGRAM_CHAT_ID` and `TELEGRAM_THREAD_ID` were set as environment variables at build time. CI reads them from repository secrets.

## Permissions

| Permission | Why |
| :--- | :--- |
| Accessibility service | Recognise Shorts, Reels and Spotlight screens and count swipes. |
| `SYSTEM_ALERT_WINDOW` | Draw the blocking overlay over other apps. |
| `INTERNET` | Check for updates and send feedback you submit. Nothing else. |
| `RECEIVE_BOOT_COMPLETED` | Restore the service after a reboot. |
| `SCHEDULE_EXACT_ALARM`, `WAKE_LOCK` | Keep timers and the service reliable. |
| `POST_NOTIFICATIONS` | Show the service notification. |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Stop the system from killing the service. |

## Privacy

Blocking decisions are made on your device. The service reads view IDs and sizes of what is on screen. It does not store or send screen text. Settings, the password and the bypass-reason log are stored locally in `SharedPreferences`; the password is stored as plain text. The app uses the network only for update checks (Indus Appstore, GitHub releases and a version file on GitHub Pages) and for feedback you send.

## If Shorts are not caught

Detection works by matching the internal view IDs of the YouTube, Instagram and Snapchat apps. Those IDs are not public and can change with any app update, so detection can stop working without any change here. It has not been checked against current versions of those apps.

You can fix it on the phone without rebuilding. In Developer Settings, open **Detection Tools**:

1. Turn on **Detection report**.
2. Open the app and watch a Short or Reel for a few seconds.
3. Return to Shorts Blocker and tap **Copy report**.
4. In the report, look for a big view (the player or pager) with `blocked=0`. Its class and size fit a full-screen player.
5. Type a distinctive part of its ID (at least 4 characters) into **Extra view IDs** for that app. Extra IDs are matched in addition to the built-in rules.
6. Turn the report off when done. **Clear** empties it.

The report keeps only view IDs, class names and sizes, never screen text. If something else (for example a bottom bar) is wrongly blocked, remove the extra ID you added.

## Known limitations

- Detection depends on app view IDs (see above).
- The password is friction, not protection: it is stored in plain text and anyone with device access can disable the service.
- On some phones (for example Xiaomi), the onboarding only covers auto-start, not battery optimisation. Set battery to "No restrictions" for the app by hand.
- The update checker still points at the repository `hariom2008h/Block-scroll`.

## License

No license file is included in this repository, so no open-source license is granted. Add a `LICENSE` file to choose one.
