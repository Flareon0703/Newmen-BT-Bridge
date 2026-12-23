# Compatibility report

Status for version 1.0.0. This report separates **what the platform documents** from **what has been tested on real hardware**. No physical hardware result is claimed here.

## Primary target: Retroid Pocket 4 Pro

### Device facts (vendor specifications and Android platform)

- Handheld Android device, **Android 13**, **MediaTek Dimensity 1100** SoC, **6 GB RAM**, **Bluetooth 5.2**, **USB-C with USB host (OTG)**, 4.7-inch 750×1334 90 Hz display.
- Android 13 is API level 33, above the API 28 minimum for `BluetoothHidDevice`.
- Android's USB host API (`UsbManager`, `UsbDeviceConnection`) is part of the platform since API 12 and available to apps without root.

### Required capabilities and how the app handles them

| Capability | Platform mechanism | App behaviour | Verified on this device? |
| --- | --- | --- | --- |
| Bluetooth HID Device role | `BluetoothHidDevice` (API 28+), profile `BluetoothProfile.HID_DEVICE`, system property `bluetooth.profile.hid.device.enabled` on some firmware | Requests the HID Device proxy (5 s timeout), registers a keyboard SDP record (8 s timeout), retries with backoff, shows the live state in Device Manager and Compatibility info | **Pending** |
| USB host keyboard access | `UsbManager`, `claimInterface(force = true)`, `UsbRequest` interrupt-IN | Claims the keyboard interface, detaches Android's HID driver, tries boot protocol, falls back to report-descriptor parsing | **Pending** |
| Background HID registration | Foreground service with type `connectedDevice`; AOSP `HidDeviceService` unregisters apps below foreground importance | Foreground service with ongoing notification keeps the registration alive; re-registers if lost | **Pending** |
| USB permission | `UsbManager.requestPermission` with a mutable PendingIntent | System dialog per keyboard; retried from the dashboard | **Pending** |
| Android 13 notifications | `POST_NOTIFICATIONS` runtime permission | Requested on first launch; bridge still runs if denied | **Pending** |
| Bluetooth runtime permissions | `BLUETOOTH_CONNECT`, `BLUETOOTH_SCAN` (never for location); on Android 11 and lower, `ACCESS_FINE_LOCATION` only when scanning | Requested on first launch; scan optional. On Android 9–11 the app prompts for location at the moment **Scan for PCs** is tapped and never uses it for anything else | **Pending** |

### Firmware risks on handhelds

The Android API exists on every Android 9+ device, but the HID Device role depends on the Bluetooth stack and system properties. Community reports for other devices show that some ROMs expose it and some do not. On MediaTek-based handhelds this has not been verified by the author.

The app does not assume support. It shows one of these states in **Settings → Compatibility info** and **Device Manager**:

- **Ready** — proxy connected and SDP registration confirmed. The bridge can send reports.
- **Not available** — the proxy or registration was refused or timed out. Reboot, toggle Bluetooth, retry. If it persists, the firmware likely disables the profile. Without root the property cannot be changed, and this app does not use root or hidden APIs.
- **Error** — registration was accepted but not confirmed in 8 s. The app keeps retrying with backoff.

### Expected outcome

Expected to work on a stock Retroid Pocket 4 Pro running Android 13, because `BluetoothHidDevice` is a standard AOSP API and the hardware includes Bluetooth 5.2 and USB-C OTG. **This expectation is not proof.** The release is marked as hardware validation pending until the protocol in [HARDWARE_VALIDATION.md](HARDWARE_VALIDATION.md) is completed.

## Hosts

| Host | Expected behaviour | Method | Status |
| --- | --- | --- | --- |
| Windows 10 | Appears as a standard Bluetooth HID keyboard; no driver or app | Windows pairs with standard HID over Bluetooth Classic; HID keyboard class is built in | **Pending** |
| Windows 11 | Same as Windows 10 | Same | **Pending** |
| Android 10+ tablet/phone | Appears as a Bluetooth keyboard | Android Bluetooth HID host support is standard | Not tested |
| iPadOS | Appears as a standard keyboard; some modifier mappings differ | Standard HID keyboard | Not tested |
| macOS | Standard HID keyboard expected | Standard HID keyboard | Not tested |
| Linux (BlueZ) | Standard HID keyboard expected | Standard HID keyboard | Not tested |
| ChromeOS | Standard HID keyboard expected | Standard HID keyboard | Not tested |

### Windows-specific notes

- Windows shows the handheld's **Bluetooth adapter name** in most lists, not the SDP name `Newmen BT Bridge`.
- Windows caches the HID descriptor from the first pairing. Changing the descriptor in a future version would need "Remove device" and a new pairing on Windows.
- Some Windows adapters/versions do not connect the HID link on their own; the app connects from its side on start, on reconnect, and on **Reconnect previous**.

## Other bridge devices

Any Android 9+ device that exposes `BluetoothProfile.HID_DEVICE` and USB host support should run the app the same way. The app is built for the Retroid Pocket 4 Pro layout (small landscape screen) but adapts to wider screens.

Not supported as a bridge: devices without USB host, devices without Bluetooth, devices with Android 8 or lower (`BluetoothHidDevice` does not exist), and any firmware that disables the HID Device role.

## What was actually verified for v1.0.0

- The release APK builds, is signed, and installs as a valid Android package (`apksigner verify`, `aapt2 dump badging`).
- JVM unit tests pass for the state machine, HID descriptor parser, key mapping, boot reports and latency statistics. Results: [TESTING.md](TESTING.md).
- **Not verified:** anything that needs a real USB keyboard, a real Bluetooth radio, or Windows. See [HARDWARE_VALIDATION.md](HARDWARE_VALIDATION.md).

## Reporting compatibility results

Open an issue titled `Hardware validation: <device> firmware <build>` with the filled template from [HARDWARE_VALIDATION.md](HARDWARE_VALIDATION.md). Include the states shown in **Compatibility info** and any message from the dashboard diagnostics card.
