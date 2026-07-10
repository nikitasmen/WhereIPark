# Where I Park

A native Android app for saving one local parking location and finding it later without an account, backend, or Google Maps API key.

## What it does

- Saves the current device location when you tap **Park here**.
- Persists the saved car pin locally with Preferences DataStore.
- Shows the saved pin and current location on an OpenStreetMap map using osmdroid.
- Shows the distance back to the saved spot.
- Opens the saved spot in any installed maps app through a standard `geo:` intent.

## Tech stack

- Kotlin
- Jetpack Compose
- AndroidX DataStore
- Google Play Services location provider
- osmdroid / OpenStreetMap

## Build

Open this folder in Android Studio and run the `app` configuration on an Android device or emulator.

This repository does not currently include a Gradle wrapper because the workspace did not have a Gradle executable available to generate one. For CLI builds, install Gradle or generate a wrapper from Android Studio, then run:

```sh
gradle test assembleDebug
```

This workspace has an Android SDK at `/Users/hub/Library/Android/sdk`, recorded in `local.properties`.
