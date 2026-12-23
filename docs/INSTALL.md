# Install Newmen BT Bridge

Newmen BT Bridge is a free Android app (Android 9 / API 28 or newer). It needs no root and no paid components.

## What you need

- Retroid Pocket 4 Pro (Android 13) or another Android 9+ device with USB host support and the Bluetooth HID Device role.
- Newmen GM326 keyboard (or another USB HID keyboard).
- USB-C OTG adapter that fits the keyboard's USB-A plug.
- Windows 10 or 11 PC with Bluetooth.

## Install the APK

### Option A: direct on the Retroid

1. Copy `NewmenBTBridge-v1.0.1.apk` to the handheld (USB cable, SD card, or download).
2. Open the file in the Files app.
3. If Android asks, allow the Files app to install unknown apps.
4. Tap **Install**, then **Open**.

### Option B: with adb

```bash
adb install -r NewmenBTBridge-v1.0.1.apk
```

### Option C: build from source

Requirements: JDK 17, Android SDK with platform 34 and build-tools 34.0.0.

```bash
# Point the build at your Android SDK
echo "sdk.dir=/path/to/android-sdk" > local.properties

./gradlew test assembleRelease
# APK: app/build/outputs/apk/release/app-release.apk
```

The release build is signed with the project key in `keystore/newmen-bt-bridge.jks`. That key is intentionally checked in: the app guards no secrets, and one stable key lets you upgrade in place. Do not reuse this key for anything else.

## First start

1. Open **Newmen BT Bridge**.
2. Tap **Grant** when the app asks for **Nearby devices**. Android 13 also asks for **Notifications** so the bridge can show its ongoing status. Bluetooth scan is requested for the Device Manager screen; you can deny it and still pair from Windows. Internet is used only for the GitHub update check; installing an update needs "Install unknown apps" permission (asked by Android the first time).
3. For the Windows key and Alt+Tab in the system-input fallback, open **Settings → Accessibility → Newmen BT Bridge** and enable it. USB direct mode does not need it. See [SHORTCUTS.md](SHORTCUTS.md).
4. Plug the Newmen GM326 into the USB-C port through the OTG adapter. The dashboard shows it under **Connections → USB keyboard**.
5. Turn Bluetooth on.
6. Connect a host (see [PAIRING.md](PAIRING.md)).
7. The bridge starts automatically when a keyboard is attached (default settings). Otherwise tap **Start bridge**.
8. Allow the USB access dialog. Android asks once per keyboard.

When the bridge runs, the notification **Newmen BT Bridge** shows the mode, input source, and host. Keep it running. Android requires a foreground service for the Bluetooth HID registration.

## Permissions the app requests

| Permission | Why |
| --- | --- |
| Nearby devices (`BLUETOOTH_CONNECT`) | Register the HID keyboard, connect to a host, read the Bluetooth adapter state. |
| Bluetooth scan (`BLUETOOTH_SCAN`, never for location) | Search for PCs in Device Manager. Optional. |
| Location (`ACCESS_FINE_LOCATION`, Android 11 and lower only) | Android requires location permission for Bluetooth scanning on those versions. Requested only when you tap **Scan for PCs**; optional and not used for anything else. |
| Notifications (`POST_NOTIFICATIONS`) | Show the ongoing bridge notification. Optional. |
| USB access (system dialog per keyboard) | Claim the keyboard's HID interface to read key reports directly. |
| Accessibility service (optional, off by default) | Fallback capture of hardware keys when raw USB capture is unavailable and the app is in the background; while the bridge runs it also consumes external keys before Android handles Win/Alt+Tab itself. |
| Internet (`INTERNET`, HTTPS only) | Checks the public GitHub Releases API for updates. Used only when you check for updates or the launch check is on. |
| Install unknown apps (`REQUEST_INSTALL_PACKAGES`) | Lets Android's installer open a downloaded update APK after you tap Download and install. Android shows a settings prompt the first time. No silent install. |

The app does not request storage, camera, microphone, or contacts. On Android 11 and lower, Android requires location permission for Bluetooth scanning: the app asks for it only when you tap **Scan for PCs** on those versions and does not use location for anything else. A permanent notification is required on Android 13+ only if you deny the notifications permission; the service still starts.

## Uninstall

Stop the bridge, then remove the app as usual. If you enabled the accessibility fallback, turn it off in **Settings → Accessibility** first. On Windows, remove the paired handheld from **Settings → Bluetooth & devices**.
