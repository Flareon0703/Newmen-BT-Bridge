# Architecture

## Pipeline

```
Newmen GM326
  │ USB HID interrupt-IN reports (boot protocol, or descriptor-parsed report protocol)
  ▼
UsbRawManager (reader thread)
  │ 8-byte boot report + arrival timestamp (System.nanoTime)
  ▼
BridgeEngine.handlePhysicalReport
  │ BridgeCore.submit: normalise → compare with last acknowledged state
  ▼
BluetoothHidDevice.sendReport(device, id 0, report)   ← same reader thread, no queue
  ▼
Android Bluetooth stack → HID over L2CAP → Windows HID keyboard driver
```

Fallback path when raw USB capture is not active:

```
Android key events (Activity.dispatchKeyEvent or BridgeAccessibilityService)
  ▼ KeyInputHub (fan-out, deduplicated by source preference)
BridgeEngine.onSystemKey → SystemKeySource (Android key code → HID usage → boot report)
  ▼ same BridgeCore + sendReport path
```

## Modules

| Package | Responsibility |
| --- | --- |
| `core` | Pure Kotlin (JVM-testable): HID constants and boot report helpers (`Hid`, `BootReport`), report descriptor parser (`HidDescriptorParser`), state tracker (`BridgeCore`), Android key mapping (`AndroidKeyMapper`, `SystemKeySource`), latency statistics (`LatencyTracker`). |
| `usb` | `UsbRawManager`: USB permission, interface claim, boot protocol / descriptor fallback, interrupt-IN loop, LED output. `InputDeviceMonitor`: external keyboards known to Android (for detection and display). |
| `bt` | `HidDeviceManager`: HID Device profile proxy, SDP registration with timeouts and backoff, pairing, discovery, connect, auto-reconnect, report send, GET_REPORT/SET_REPORT callbacks. |
| `input` | `KeyInputHub`: shared listener hub for activity and accessibility key events. |
| `engine` | `BridgeEngine`: orchestration, mode handling, counters, trace stream for the Keyboard Tester, retry after send failure. |
| `service` | `BridgeService` (foreground service, `connectedDevice`), `BridgeAccessibilityService` (optional fallback), `NewmenApp` (engine singleton). |
| `data` | `AppSettings` (SharedPreferences + StateFlow), `DiagnosticsLog` (in-memory ring, no key content). |
| `ui` | Compose Material 3 UI: theme, components, `MainActivity`/`BridgeApp`, six screens. |

## Threading model

- **USB reader thread** (`UsbSession`): owns `UsbRequest` and calls `BridgeEngine.onRawReport` directly. In GD Gaming Mode its priority is `THREAD_PRIORITY_URGENT_AUDIO`. It calls `BluetoothHidDevice.sendReport` itself, so a report never waits in an application queue.
- **USB control thread** (`usb-hid-control`): device open, interface claim, control transfers (SET_PROTOCOL, GET_DESCRIPTOR, SET_IDLE, SET_REPORT for LEDs), and the backoff retries after a failed open or claim (1.5, 3, 6, 12 s, then it waits for Grant, a replug or Retry). The main thread never blocks on USB I/O, and the reader is not blocked by control traffic.
- **Bluetooth callback thread** (`hid-callback`): stack callbacks; re-posted to the main thread for state changes.
- **Main thread**: state machines for Bluetooth registration/connection/reconnect, UI state flows, retry runnable after send failure.
- `BridgeCore` and `LatencyTracker` are synchronized; the engine serialises transmission with `sendLock` so state tracking and the send order agree.

## State and reliability rules

- Normalisation copies the modifier byte, clears the reserved byte, drops zero and duplicate key slots, sorts key usages into a canonical order (the same key set always gives the same bytes), and turns rollover values 1–3 into a released key state.
- `BridgeCore` compares each normalised report with the **last state the host acknowledged**. Byte-identical reports are suppressed as duplicates. Any state change is returned immediately. Rapid taps are alternating states, so they are never suppressed; a held key produces identical repeats, which are suppressed (the host already has that state).
- On host connect: send an all-zero report first, then the current physical state if keys are held (for example a key held while Bluetooth reconnected).
- Release-all (an all-zero report, sent only if the host last acknowledged a non-zero state): on keyboard unplug, on bridge stop (before the HID app is unregistered), on a manual Disconnect, and before switching to a different host (best effort). On a Bluetooth link drop or HID registration loss the link is already gone and no report can be sent: Android tears the HID connection down, Windows clears its key state, and the bridge sends a clean-slate report on the next connect.
- Send failure: immediate one-time retry; if it still fails, the physical state is retried up to 5 times at 40 ms intervals on the main thread. The host's last acknowledged state is kept, so a later change is never lost.
- Rollover (`ErrorRollOver`, usages 1–3) releases all keys and is counted. Malformed short reports are rejected and counted.

## Bluetooth HID details

- `BluetoothHidDevice` API 28+. SDP: name `Newmen BT Bridge`, subclass `SUBCLASS1_KEYBOARD`, 63-byte standard boot keyboard descriptor (report ID 0, 8 modifier bits, reserved byte, 5 LED output bits + padding, 6-byte key array).
- Profile proxy acquisition has a 5 s timeout; registration has an 8 s timeout. Both retry with backoff and set `HidRegStatus` (`IDLE`, `ACQUIRING_PROXY`, `REGISTERING`, `REGISTERED`, `UNAVAILABLE`, `ERROR`) for the UI.
- Registration owners are reference counted: `service` while the bridge runs, `deviceManager` while Device Manager is open, `compatibility` while Compatibility info is open. The last owner to release unregisters the app.
- A manual **Disconnect** stays in force until the user taps Connect, Pair, Reconnect previous, or starts the bridge again. Opening Device Manager or Compatibility info takes a registration owner but never re-enables auto-connect.
- Connect timeout 12 s; reconnect backoff 1, 2, 4, 8, 15, 30 s; registration retry backoff 0.5, 1, 2, 4, 8, 15 s; proxy retry backoff 3, 6, 12, 20 s.
- Discovery uses `ACTION_FOUND`; pairing uses `createBond()`; discoverable mode uses `ACTION_REQUEST_DISCOVERABLE` (300 s). A device that bonds during the discoverable window is connected automatically.

## GD Gaming Mode

What changes compared with Normal mode:

1. USB reader thread priority `THREAD_PRIORITY_URGENT_AUDIO` (set with `Process.setThreadPriority` for the reader thread).
2. Screen stays on while the bridge runs (setting **Keep the screen awake in GD mode**, default on).

What does not change: there is no queue, buffer, smoothing, debounce, or batching in either mode. Normal mode is already a direct pass-through; GD mode only adds scheduling priority and display policy.

## Latency measurement in the app

`LatencyTracker` records `System.nanoTime()` after `UsbRequest.requestWait()` returns, and again after `sendReport()` returns on the same thread. The difference is stored in a 4096-sample ring; the Performance Monitor shows average, p50, p95, p99, max. This is **internal processing time** only. It excludes keyboard scan time and USB polling, Bluetooth transmission and scheduling, and Windows processing.

## UI

Jetpack Compose, Material 3, dark theme. `MainActivity` hosts `BridgeApp`, which owns navigation (`Crossfade` over six screens), permission launchers, the discoverable launcher, stats polling every 250 ms, keep-screen-on, and HID registration ownership for Device Manager. Screens: Dashboard, Device Manager, Keyboard Tester, Performance Monitor, Settings, Compatibility info.

The Keyboard Tester mirrors the engine's trace stream while the bridge runs, and captures external key events directly while it is stopped. It never logs key identities to disk or logcat.

## Build

- AGP 8.5.2, Kotlin 2.0.21, Compose BOM 2024.10.01, compileSdk/targetSdk 34, minSdk 28.
- Dependencies: AndroidX core-ktx, activity-compose, lifecycle-runtime-compose, Compose UI/foundation/material3, material-icons-extended, JUnit 4 for unit tests. No paid or closed dependencies.
- Release build: R8 code minification and resource shrinking are on (the 35 MB `material-icons-extended` library shrinks to only the icons the UI uses). Signed with the checked-in project key (`keystore/newmen-bt-bridge.jks`).
