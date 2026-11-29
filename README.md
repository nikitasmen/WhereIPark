# Where I Park

A native Android app for saving one local parking location and finding it later without an account, backend, or Google Maps API key.

## What it does

- Saves the current device location when you tap **Park here**.
- Persists the saved car pin locally with Preferences DataStore.
- Shows the saved pin and current location on an OpenStreetMap map using osmdroid.
- Shows the distance back to the saved spot.
- Opens the saved spot in any installed maps app through a standard `geo:` intent.

## Auto-save when you leave the car (optional)

Tap the Bluetooth icon on a saved car and pick the car's paired device (CarPlay/Android Auto/radio).
When the phone disconnects from it, a short foreground service takes one GPS fix, saves it and
uploads it to the sync server in `backend/` (deployed on the Pi as a Docker container). The app pulls from the server on every open,
and retries uploads that failed (e.g. no signal underground).

Needs location set to **Allow all the time**. To enable the server, add to `local.properties`:

```properties
park.serverUrl=https://park.nikmen.duckdns.org:8443
```

Then tap **Sign in to sync with home server** in the app: Google SSO in the browser hands the app
its own token (PKCE, stored hashed on the server, expires after 30 days unused). Without the URL the
app stays local-only.

## Tech stack

- Kotlin
- Jetpack Compose
- AndroidX DataStore
- Google Play Services location provider
- osmdroid / OpenStreetMap

## Build & install

### Prerequisites

- JDK (any recent version)
- Android SDK with `platforms;android-35` and `build-tools;35.0.0`

Install the SDK via command line tools (no Android Studio needed):

```sh
# Download command-line tools from https://developer.android.com/studio#command-tools
mkdir -p ~/Library/Android/sdk/cmdline-tools
unzip commandlinetools-*.zip -d /tmp/cmdtools
mv /tmp/cmdtools/cmdline-tools ~/Library/Android/sdk/cmdline-tools/latest

export ANDROID_HOME=~/Library/Android/sdk

# Accept licenses and install required packages
yes | $ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager --licenses
$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager "platform-tools" "platforms;android-35" "build-tools;35.0.0"
```

`local.properties` already points to `~/Library/Android/sdk`. Adjust `sdk.dir` if your SDK lives elsewhere.

### Build

```sh
./gradlew assembleDebug
```

APK is output to `app/build/outputs/apk/debug/app-debug.apk`.

### Install to a connected device

Enable **USB debugging** on your Android device, connect via USB, then:

```sh
~/Library/Android/sdk/platform-tools/adb install -r app/build/outputs/apk/debug/app-debug.apk
```

If you get `INSTALL_FAILED_UPDATE_INCOMPATIBLE` (signature mismatch with an existing install):

```sh
~/Library/Android/sdk/platform-tools/adb uninstall com.whereipark.app
~/Library/Android/sdk/platform-tools/adb install app/build/outputs/apk/debug/app-debug.apk
```
