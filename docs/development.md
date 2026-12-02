# Development

How to build, test and release Spamless SMS. The design and its reasons are in
[superpowers/specs/2026-11-29-sms-spam-filter-design.md](superpowers/specs/2026-11-29-sms-spam-filter-design.md).

## Local setup (Android)

- **JDK 17 or newer** (CI uses Temurin 17; JDK 21 works too). Set `JAVA_HOME` if `java` on your `PATH`
  is older.
- **Android SDK** with `platforms;android-37.0`, a recent `build-tools` and `platform-tools`. Point Gradle
  at it with `ANDROID_HOME` or `sdk.dir=…` in `android/local.properties` (git-ignored).
- **Emulator (optional):** any x86_64 system image, API 28 or newer, for the device tests. A Google Play or
  `google_apis` image comes with Google Messages, which the listener is tested with.

Gradle, AGP and Kotlin come from the wrapper; the app has no runtime dependencies.

## Test and build

Run these in `android/`:

| What | Command |
|---|---|
| JVM tests (rules, matcher, time limits, community lists, lint) | `./gradlew testDebugUnitTest` |
| Debug APK | `./gradlew assembleDebug` → `app/build/outputs/apk/debug/app-debug.apk` |
| Device tests (emulator or phone connected; uninstalls the app, wiping its data) | `./gradlew connectedDebugAndroidTest` |
| Release APK (unsigned unless the signing variables below are set) | `./gradlew assembleRelease` |

The version comes from `-PversionName=1.2.3` (default `0.0.1`); `versionCode` is
`major * 10000 + minor * 100 + patch`.

### Trying the listener on an emulator

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell cmd notification allow_listener io.github.hnsiri.spamless/io.github.hnsiri.spamless.SpamListener
adb emu sms send 5550001111 "Congratulations! You have won a \$1000 gift card. Claim now: http://bit.ly/3xYz"
```

Open Spamless and tap **Update lists** first, or no community rules are loaded.

## CI

- `.github/workflows/ci.yml`, on every push and pull request:
  - `android`: JVM tests and the debug APK (uploaded as artifact `app-debug`; each run signs with a new
    debug key, so uninstall before installing one from another run);
  - `android-emulator`: the device tests on an API 34 emulator, so the community lists are checked on
    Android's own regex engine (ICU), not only the JDK's.
- `.github/workflows/release.yml`, on a pushed tag `v*`:
  - `android`: builds the signed release APK, checks it with `apksigner verify`, fails if it is larger
    than 1 MB, and uploads it as artifact `apk` named `spamless-<version>.apk`;
  - `release`: creates the GitHub release for the tag with every artifact attached and generated notes.

## Releasing

1. Make sure `main` is green in CI.
2. Tag and push: `git tag v0.1.0 && git push origin v0.1.0`.
3. Watch it with `gh run watch`, then check `gh release view v0.1.0`.

### Signing key

Release builds are signed only when these environment variables are set (see
`android/app/build.gradle.kts`):

| Variable | Value |
|---|---|
| `SPAMLESS_KEYSTORE` | path to the keystore file |
| `SPAMLESS_KEYSTORE_PASSWORD` | keystore password |
| `SPAMLESS_KEY_ALIAS` | key alias (`spamless`) |
| `SPAMLESS_KEY_PASSWORD` | key password |

`release.yml` sets them from four repository secrets. The keystore itself is stored base64-encoded in
`SPAMLESS_KEYSTORE_BASE64` and written to a temporary file during the build.

Create the key once, outside the repo (`*.jks` is git-ignored anyway). This makes a random password
(`keytool` refuses one shorter than 6 characters) and sets all four secrets from it:

```sh
PW=$(openssl rand -base64 24)
keytool -genkeypair -keystore spamless-release.jks -alias spamless -keyalg RSA -keysize 4096 -validity 36500 -storepass "$PW" -dname "CN=Spamless SMS"
base64 -w0 spamless-release.jks | gh secret set SPAMLESS_KEYSTORE_BASE64
printf %s "$PW" | gh secret set SPAMLESS_KEYSTORE_PASSWORD
printf %s "$PW" | gh secret set SPAMLESS_KEY_PASSWORD
printf spamless | gh secret set SPAMLESS_KEY_ALIAS
echo "$PW"
```

`keytool` makes a PKCS12 keystore, where the key password is the keystore password, so both password
secrets get the same value.

**Back up the keystore and the printed password in two places outside the repo.** GitHub never shows a
secret again, and the keystore can't sign without its password. Android only installs an
update signed with the same key, so losing it means every user has to uninstall (losing their rules and
count) to get a new version.

## Install from a computer

This is the way around Android's developer-verification warning, and it doesn't need "Allow restricted
settings" either.

1. On the phone: **Settings → About phone**, tap **Build number** seven times, then **Settings → System →
   Developer options → USB debugging** on.
2. On the computer: install Android's
   [platform-tools](https://developer.android.com/tools/releases/platform-tools), connect the phone by
   USB and accept the prompt on the phone.
3. Download `spamless-<version>.apk` from the releases page and run `adb install spamless-<version>.apk`.
4. Turn USB debugging off again if you like.

The debug build (from CI or `assembleDebug`) and the release build are signed with different keys.
Uninstall one (`adb uninstall io.github.hnsiri.spamless`) before installing the other; that erases the
app's rules and count.

## iOS

Not built yet. It will be a SwiftUI app with a Message Filter Extension and a Share extension. The macOS
CI runner signs it with an App Store Connect API key and uploads it to TestFlight, and it ships on the App
Store (see the spec).
