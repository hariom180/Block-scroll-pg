# Build aur push

## Versions

| | |
| --- | --- |
| JDK | 17 |
| Gradle | 9.3.1 |
| Android Gradle Plugin | 9.1.1 |
| Kotlin | 2.2.10 |
| compileSdk / targetSdk / minSdk | 36.1 / 36 / 26 |
| Compose BOM | 2024.09.00 |

## GitHub par APK (phone se bhi ho sakta hai)

1. github.com/new par `ruko` naam ki khali repository banayein.
2. Code `main` branch mein push karein.
3. **Actions → Build APK** apne aap chalega (`.github/workflows/build.yml`, `main` ya `ruko` branch).
4. Poora hone par `ruko-debug-apk` download karein, zip kholein, APK install karein.

Har build nayi debug key se sign hoti hai, isliye naya APK lagane se pehle purana uninstall karein.
Publish karne se pehle apni release key banani hogi. Use repository mein kabhi mat rakhein;
GitHub Secrets mein rakhein.

## Computer par

Android Studio mein folder kholein aur Run dabayein.

## Phone par pehli baar

Accessibility switch "Restricted" dikhe to: App info → ⋮ → Allow restricted settings.
