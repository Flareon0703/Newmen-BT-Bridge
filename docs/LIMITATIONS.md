# Known limitations

These are honest limits of version 1.0.1. Items marked **pending** need physical hardware validation on a Retroid Pocket 4 Pro and a Windows PC.

## Hardware and firmware

- **Firmware HID Device role is required.** The app uses Android's `BluetoothHidDevice` (API 28+). It cannot work if the firmware does not expose `BluetoothProfile.HID_DEVICE`. The app detects this and reports it, but cannot bypass it without root or hidden APIs, which this project does not use.
- **No root, no custom ROM, no companion software.** The bridge relies only on public Android SDK APIs.
- **Physical validation pending.** The author had no Retroid Pocket 4 Pro or Windows PC in the build environment. The APK was built and unit-tested on the JVM; USB capture, HID registration, pairing, and Geometry Dash latency on real hardware are **not yet verified**. See [HARDWARE_VALIDATION.md](HARDWARE_VALIDATION.md) for the exact test protocol.

## Keyboard features

- **6-key rollover on the Bluetooth side.** The published report descriptor is the standard boot keyboard: all 8 modifiers plus up to 6 non-modifier keys. A 7th simultaneous non-modifier key is counted as an overflow and not sent. Normal typing, arrows, F1–F12, numpad keys, and Geometry Dash tapping are far below this limit.
- **Consumer and media keys are not bridged.** Volume, mute, play/pause, brightness, and similar keys normally live on a separate HID consumer-control interface. Only the keyboard interface is claimed and forwarded. They also do not work through the fallback path.
- **No NKRO, no key-remapping, no macros, no layers.** Raw USB reports are forwarded unchanged in boot format, and system fallback maps Android key codes to standard HID usages with the US ANSI usage table. The host's own layout (for example UK English) applies because HID carries usages, not characters.
- **One host at a time.** There is no multi-host broadcasting.
- **LED forwarding only in raw USB mode.** Caps Lock / Num Lock / Scroll Lock LEDs from the host are sent back to the keyboard when raw USB capture is active. In fallback mode Android handles LEDs itself and they can differ from Windows.

## Input capture

- **Raw USB capture detaches Android's keyboard driver.** While the bridge runs in USB direct mode, keys go to the PC, not to Android. Android apps on the handheld do not receive them. This is intentional; it is what makes background operation possible without root.
- **Raw USB capture needs the keyboard's HID interface.** Keyboards with unusual composite descriptors fall back to the descriptor parser, which understands keyboard key arrays and NKRO bitmaps. If neither matches, the bridge falls back to system input.
- **Fallback capture and Android shortcuts.** Foreground capture only works while the app is visible, and Android's system dispatcher handles Alt+Tab and the Windows/Meta key before a normal app receives them. The optional accessibility service captures keys system-wide; while the bridge runs it consumes external key events after forwarding, so Android does not open its app switcher on Alt+Tab and does not act on the Windows key. When the bridge is stopped, keys pass through to Android normally. Android still handles power and volume keys first. See [SHORTCUTS.md](SHORTCUTS.md).
- **Windows key lock on some keyboards.** Some gaming keyboards (GM326 family included) can disable the Windows key in the keyboard itself (often Fn+Win). The bridge forwards the GUI modifier unchanged; check the keyboard lock if Win does nothing in USB direct mode.
- **Boot keyboard report limits.** A combined NKRO descriptor bitmap is supported, but the Bluetooth report is still the standard boot report: 8 modifier bits, 6 key slots, no report IDs other than 0.
- **Some keys cannot be bridged in fallback mode.** Android's system keys (Home, Back, Power, volume, gamepad buttons) have no HID equivalent and are ignored. Keyboard keys (letters, digits, modifiers, F1–F12, arrows, nav cluster, numpad, punctuation) are mapped.
- **Built-in handheld controls are ignored.** Only external hardware keyboards (not virtual devices, not the handheld's own gamepad/buttons) are bridged.

## Bluetooth behaviour

- **Android may unregister HID apps that lose foreground importance.** The bridge runs a foreground service to prevent this. If a firmware still drops registration, the app re-registers with backoff.
- **Do not open Android system Bluetooth settings while registered.** It can drop the registration on some ROMs. Use Device Manager's Make discoverable and Scan instead. The bridge recovers if it happens.
- **Device name.** Windows shows the handheld's Bluetooth adapter name, not "Newmen BT Bridge" (the SDP record name). Some Windows versions list the SDP name in device properties.
- **Host-side reconnect policy.** Some Windows setups do not re-open the HID link until the handheld connects. The app handles this with auto-connect on start, auto-reconnect with backoff, and the manual Reconnect button.
- **Descriptor caching.** Windows caches the descriptor from the first pairing. Any future change to the descriptor needs a remove-and-repair on Windows.

## Latency

- **Version 1.0.1 changes do not touch the USB hot path.** The accessibility consume decision and the event inspector run outside the USB reader path. The descriptor parser change runs once at open time. End-to-end latency after 1.0.1 is **pending** hardware measurement; the last reported user figure was a 4.65 ms median end-to-end on 1.0.0.
- **Zero latency is impossible.** Bluetooth radio transmission, scheduling, USB polling (the keyboard's own report interval), and Windows HID processing add delay that the app cannot remove.
- **The in-app latency figure is internal processing only.** It measures input arrival to `sendReport()` return, on the reader thread. It is not end-to-end latency. End-to-end latency needs external measurement (see [PERFORMANCE.md](PERFORMANCE.md)) and is **pending** on physical hardware.
- **GD Gaming Mode is a priority and policy mode, not a different protocol.** It raises the USB reader thread to urgent-audio priority and keeps the screen on. The report path is the same direct, zero-buffer path in both modes.

## Testing

- Automated JVM tests cover state tracking, HID descriptor parsing, key mapping, boot reports, and latency statistics. They do not exercise Android USB or Bluetooth stacks.
- No emulator run could validate Bluetooth HID Device or USB host capture, because emulators do not provide real Bluetooth HID or USB hardware. UI and background behaviour on the device are **pending** physical validation.
