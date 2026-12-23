# Newmen BT Bridge

A free, open-source Android app that turns a Retroid Pocket 4 Pro into a low-latency USB-to-Bluetooth keyboard bridge for a wired **Newmen GM326** keyboard on **Windows 10/11**. Built with Geometry Dash in mind.

```
Newmen GM326 ──USB──▶ Retroid Pocket 4 Pro ──Bluetooth HID──▶ Windows PC
                        (Newmen BT Bridge)
```

> **Release status: v1.0.0 — automated checks passed, physical hardware validation pending.**
> The APK builds, is signed, and its core logic passes unit tests. The author's build machine had no Retroid Pocket 4 Pro and no Windows Bluetooth host, so USB capture, HID registration, pairing and Geometry Dash latency on real hardware are **not yet verified**. The app reports the real state of every capability on screen, and [docs/HARDWARE_VALIDATION.md](docs/HARDWARE_VALIDATION.md) gives the exact validation steps. No hardware test results are invented here.

## What it does

- **USB keyboard capture without root.** Claims the keyboard's HID interface through Android's USB host API, detaches Android's keyboard driver, and reads HID reports directly (boot protocol, or a parsed report descriptor if the keyboard refuses boot protocol).
- **Direct Bluetooth HID forwarding.** Sends every key-down and key-up immediately as a standard Bluetooth HID boot-keyboard report through `BluetoothHidDevice`. No queue, no batching, no smoothing, no debounce.
- **GD Gaming Mode.** Raises the USB reader thread to urgent-audio priority and keeps the screen awake. Normal mode already uses the same direct path.
- **Safe state handling.** Clean-slate sync on connect, release-all when the keyboard unplugs, when the bridge stops, when you disconnect, and before switching hosts, so keys do not stick. If the Bluetooth link drops, Android closes the HID connection and Windows clears its key state; the bridge sends a fresh clean-slate report when the link returns.
- **Reliable link management.** HID registration with timeouts and backoff, auto-connect to the last host, auto-reconnect after link drops, pairing from Windows (Make discoverable) or from the handheld (scan).
- **Fallback input.** If raw USB capture is unavailable, the bridge falls back to Android key events: foreground activity capture, or an optional accessibility service for system-wide capture.
- **Six screens.** Dashboard, Device Manager, Keyboard Tester, Performance Monitor, Settings, Compatibility info. Dark gaming theme.

## Hardware

- Retroid Pocket 4 Pro (Android 13, MediaTek Dimensity 1100, Bluetooth 5.2, USB-C OTG with a USB-A adapter).
- Newmen GM326 wired keyboard (other USB HID keyboards work too).
- Windows 10 or 11 PC with Bluetooth. No driver, installer or companion software on the PC.
- Any Android 9+ device with USB host and the Bluetooth HID Device role is expected to work.

## Quick start

1. Install `NewmenBTBridge-v1.0.0.apk` on the Retroid. See [docs/INSTALL.md](docs/INSTALL.md).
2. Open the app, grant **Nearby devices** (and notifications).
3. Plug the GM326 into the Retroid through a USB OTG adapter. Accept the USB access dialog.
4. Open **Device Manager**, wait for **HID Device service: Ready**, tap **Make discoverable**.
5. On Windows: **Settings → Bluetooth & devices → Add device → Bluetooth**, pick the handheld name shown under **Visible as**, accept the prompt on the Retroid.
6. Tap **Start bridge** if it is not already running (it auto-starts when a keyboard is attached by default). Turn on **GD Gaming Mode** for Geometry Dash.

Detailed pairing: [docs/PAIRING.md](docs/PAIRING.md). Problems: [docs/TROUBLESHOOTING.md](docs/TROUBLESHOOTING.md).

## GD Gaming Mode

- Every key-down and key-up is forwarded the moment its USB report arrives, on the thread that received it.
- GD mode sets the USB reader thread priority to `THREAD_PRIORITY_URGENT_AUDIO` and keeps the screen on (setting).
- A release-all report is sent when the keyboard unplugs, when the bridge stops, when you tap Disconnect, and before switching to another host (best effort). A Bluetooth link drop or adapter-off event cannot carry a report: the HID connection closes and Windows clears its key state; the next connect starts from a clean slate.
- What it cannot do: remove USB polling time, Bluetooth air time, or Windows processing time. The app never claims zero latency.

Latency is measured, not guessed: **Performance Monitor** shows internal processing time (input arrival → `sendReport()` return, p50/p95/p99/max over 4096 samples). That number is not end-to-end latency. The end-to-end measurement method and a results template are in [docs/PERFORMANCE.md](docs/PERFORMANCE.md).

## Compatibility summary

| Device | Role | Status |
| --- | --- | --- |
| Retroid Pocket 4 Pro (Android 13) | Bridge | Expected to work (AOSP `BluetoothHidDevice` API); **hardware validation pending** |
| Windows 10 / 11 | Host | Standard Bluetooth HID keyboard; **hardware validation pending** |
| Android 9+ with HID Device role + USB host | Bridge | Expected to work; not tested by the author |
| Android / iPadOS / macOS / Linux / ChromeOS | Host | Standard HID keyboard expected; not tested by the author |

Full report: [docs/COMPATIBILITY.md](docs/COMPATIBILITY.md).

## Known limitations

6-key rollover plus 8 modifiers on the Bluetooth side, consumer/media keys are not bridged, one host at a time, raw USB mode detaches Android's keyboard driver, fallback capture needs the foreground app or the accessibility service, and the HID Device role must be exposed by the firmware. Full list: [docs/LIMITATIONS.md](docs/LIMITATIONS.md).

## Testing

- Automated JVM unit tests cover the bridge state machine, HID descriptor parsing, Android key mapping, boot reports and latency statistics: **57 tests, 0 failures** in each of the debug and release variants (114 executions). See [docs/TESTING.md](docs/TESTING.md).
- The release APK (`dist/NewmenBTBridge-v1.0.0.apk`, 1.95 MB, R8-minified) is signed, zipaligned, and was checked with `apksigner`, `zipalign`, `aapt2` and `dexdump`.
- Physical validation on a Retroid Pocket 4 Pro and a Windows host is **pending**. The complete protocol and results template are in [docs/HARDWARE_VALIDATION.md](docs/HARDWARE_VALIDATION.md).

## Project layout

```
app/src/main/java/com/newmen/btbridge/
  core/      HID constants, report helpers, descriptor parser, state tracker, key mapper, latency stats
  usb/       raw USB HID reader, external keyboard monitor
  bt/        Bluetooth HID Device manager (registration, pairing, reconnect, reports)
  input/     key event hub for the fallback path
  engine/    bridge orchestration, counters, tester trace
  service/   foreground service, accessibility service, Application
  data/      settings, in-memory diagnostics log
  ui/        Compose theme, components, MainActivity, screens
docs/        install, pairing, troubleshooting, compatibility, performance, testing, limitations, architecture, hardware validation
keystore/    project signing key (public, guards no secrets)
```

## Build from source

Requirements: JDK 17, Android SDK platform 34, build-tools 34.0.0. No paid tools or services.

```bash
echo "sdk.dir=/path/to/android-sdk" > local.properties
./gradlew test assembleRelease
```

Output: `app/build/outputs/apk/release/app-release.apk` (signed with the project key). Tests: `./gradlew test`. Details in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## Documentation

- [Install](docs/INSTALL.md)
- [Pairing](docs/PAIRING.md)
- [Troubleshooting](docs/TROUBLESHOOTING.md)
- [Compatibility report](docs/COMPATIBILITY.md)
- [Performance report and measurement method](docs/PERFORMANCE.md)
- [Testing](docs/TESTING.md)
- [Known limitations](docs/LIMITATIONS.md)
- [Architecture](docs/ARCHITECTURE.md)
- [Hardware validation protocol](docs/HARDWARE_VALIDATION.md)
- [Changelog](CHANGELOG.md)

## Licence

MIT. See [LICENSE](LICENSE). Not affiliated with Newmen, Retroid or RobTop Games. Geometry Dash is a trademark of its owner; the name is used only to describe the intended use case.
