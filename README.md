# Pling

An Android app that gives each app its own notification sound, all made from the chime you already use. It is a clone of [Tine](https://play.google.com/store/apps/details?id=com.polyhistor.tine), written from scratch with its own code and design, and is not affiliated with it.

## What it does

- Changes the pitch, speed, volume and number of rings of your notification sound.
- Suggests sounds that are easy to tell apart from the ones you already use.
- Starts from your phone's chime, the app's own sound or any other notification sound.
- Sets a different sound for each notification category of an app.
- Tells you when a sound was changed outside Pling, and restores the original when you remove one.

Pling saves each sound to `Notifications/` and sets it on the other app's notification category. Android plays it from there, so Pling does not need to be running.

## Install

Download `Pling-<version>.apk` from the [latest release](https://github.com/mahme05/Pling/releases/latest) and open it on your phone.

## Set up a sound

1. Tap **Add an app**, pick an app and a sound, then tap **Use this sound**.
2. Allow notification access. Pling uses it to see which app rang and to change its sound. It does not read what notifications say, and it has no internet permission.
3. If asked, link any nearby device. Android only lets an app change another app's sound if it is linked to a device. Pling never connects to it. Bluetooth or Wi-Fi, and Location, must be on while you do this.
4. Tick the categories that should ring with the new sound.

You can skip steps 2 to 4 and pick the saved "Pling - …" sound in Android's own notification settings.

**On Samsung phones**, categories are hidden at first. Open Settings > Notifications > Advanced settings and turn on "Manage notification categories for each app".

## Build

You need JDK 21 and the Android SDK with platform 37.2. The app runs on Android 10 and later.

```sh
./gradlew testDebugUnitTest assembleDebug
```

This makes a debug build for development only. Anyone with adb access to the phone can read a debug build's data, so install the signed release for everyday use.

To publish a release, raise `versionCode` and `versionName` in `app/build.gradle.kts`, then push a matching tag such as `v1.1`. GitHub Actions tests, builds, signs and publishes the APK.

## Status

The full flow was tested on an Android 37.2 emulator. Setting sounds automatically has not been confirmed on a Samsung phone yet.

## License

[MIT](LICENSE)
