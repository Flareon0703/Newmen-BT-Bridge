# Windows key, Alt+Tab and shortcut forwarding

Status for version 1.0.1. This page records the investigation, the changes and what is still unverified. The build machine had no Retroid Pocket 4 Pro, no Newmen GM326 and no Windows host, so every hardware result below is marked **pending**.

## Reported problems

1. The physical **Windows key** on the Newmen GM326 did not reach Windows.
2. **Alt+Tab** opened the Retroid Pocket 4 Pro's own app switcher instead of reaching Windows.

Other typing worked through the bridge, with a reported median end-to-end latency of 4.65 ms (user report, measured before 1.0.1).

## Root cause

The bridge has two input paths:

| Path | How keys arrive | Does Android see the keys? |
| --- | --- | --- |
| USB direct (primary) | `UsbRawManager` claims the keyboard's USB HID interface with `claimInterface(force = true)`, detaches Android's kernel HID driver, and reads interrupt-IN reports. | No. Android's input system gets nothing. |
| System input (fallback) | Android's input system delivers key events to the app (foreground activity) or to the optional accessibility service. | Yes. Android's dispatcher handles system shortcuts first. |

The two symptoms together show that the keyboard was reaching **Android's input system** in the reported session:

- In USB direct mode the kernel driver is detached, so Alt+Tab cannot reach Android. It already goes straight to Windows.
- In the system-input fallback, Android's input dispatcher runs `PhoneWindowManager.interceptKeyBeforeDispatching` before the focused app. AOSP Android 13 consumes **Alt+Tab** there and opens the recents/app switcher. It also consumes the **Meta (GUI/Windows)** key taps and Meta combinations. A normal Android app never receives those events, so the bridge never saw the Windows key or Alt+Tab.
- In the raw USB path, the modifier byte (bits: LeftCtrl, LeftShift, LeftAlt, **LeftGUI**, RightCtrl, RightShift, RightAlt, **RightGUI**) was already copied unchanged from USB report byte 0 to the Bluetooth report byte 0. Nothing in that path dropped the GUI bits.

A second, narrower cause existed in the raw USB report-protocol fallback (`HidDescriptorParser`, used only when a keyboard refuses the boot protocol): for an NKRO keyboard whose single bitmap covers usages `0x00..0xE7` (modifiers included, no separate modifier byte), the bitmap conversion read only usages `0x04..0xDF` and dropped `0xE0..0xE7`. On such a keyboard, all eight modifiers (including Left/Right GUI) would be lost. Boot-protocol keyboards and keyboards with a separate modifier field were not affected.

## Changes in version 1.0.1

### 1. Accessibility filter consumes external keys while the bridge runs

`BridgeAccessibilityService.onKeyEvent` now:

1. ignores non-keyboard and non-external devices (the handheld's own buttons are not touched),
2. sends the event to `KeyInputHub` as before,
3. returns `true` (consume) **only while the bridge is running**.

AOSP order (source.android.com, keyboard-devices): accessibility `InputFilter` runs **before** `WindowManagerPolicy.interceptKeyBeforeDispatching` (where Alt+Tab and Meta are handled) and before delivery to apps. A consumed event therefore never reaches the Android app switcher or the Meta system action, and the bridge forwards the original modifier and key events to Windows. When the bridge is stopped, `onKeyEvent` returns `false` and Android behaves normally.

Both the key-down and key-up events of the combination are consumed, so Windows sees a complete `Alt down → Tab down → Tab up → Alt up` (or `GUI down → R down → R up → GUI up`) sequence. No shortcut is hardcoded: the mapper turns Left/Right Ctrl, Shift, Alt and Meta key codes into the eight standard HID modifier bits.

This is the only supported non-root way on Android 13. It uses the optional accessibility service that the app already had for background capture. The service still does not store or log key identities.

### 2. HID bitmap descriptors keep GUI modifiers

`HidDescriptorParser.parse` now allows a key bitmap up to 256 usages, and `toBootReport` maps any bitmap bit in usage range `0xE0..0xE7` to the correct modifier bit in report byte 0 (Left GUI = bit 3, Right GUI = bit 7) instead of dropping it. Covered by a new unit test.

### 3. Keyboard event inspector (Keyboard Tester screen)

Each event now shows:

- detected physical key and **DOWN/UP** state,
- modifier byte (`mods xx`),
- the **HID report** generated (8 bytes, hex),
- **forwarding status**: sent to host, not sent (no host), or captured only (bridge stopped).

The screen also shows the active path and an honest banner:

- USB direct: Android never sees Alt+Tab or Win; they go straight to Windows.
- System input + accessibility connected: external keys are consumed before Android shortcut handling.
- System input without accessibility: warns that Android can handle Win and Alt+Tab itself; such an event never appears in the inspector.

### 4. Shortcut compatibility report (Compatibility info screen)

A new **Shortcut compatibility** card shows the forwarding status for this device and mode for: Win+R, Win+E, Win+D, Win+Tab, Alt+Tab, Alt+F4, Ctrl+C, Ctrl+V, Ctrl+Shift+Esc, Alt+Enter. It reports the forwarding path, not a Windows-side confirmation; Windows confirmation is marked as needing the hardware validation run.

### 5. Auto updates

Settings now has an **Updates** card. The app checks the public GitHub Releases API (`Flareon0703/Newmen-BT-Bridge`) at launch (setting **Check for updates at launch**, default on) and on demand. If a newer version exists, **Download and install** downloads the release APK and hands it to Android's installer (the user must allow "Install unknown apps" once). Nothing is installed silently. No paid service and no account are used.

## Android limitations (documented, not bypassed)

These are platform rules on Android 13 (Retroid Pocket 4 Pro). Sources: AOSP `PhoneWindowManager`, Android developer docs for `AccessibilityService`, `WindowManager.LayoutParams`.

| Event / shortcut | Normal app (no accessibility) | Accessibility filter enabled (bridge running) | USB direct |
| --- | --- | --- | --- |
| Win / Meta tap and Win+letter combos | Consumed by Android before the app | Received, consumed, forwarded | Android never sees it; forwarded |
| Alt+Tab | Consumed by Android (app switcher) | Received, consumed, forwarded | Forwarded |
| Win+Tab | Android 13 passes it to apps; Android 14+ consumes it | Received, consumed, forwarded | Forwarded |
| Alt+F4, Ctrl+C/V, Ctrl+Shift+Esc, Alt+Enter | Usually reach the app / accessibility | Forwarded | Forwarded |
| Power, volume keys | Handled before input filters | **Still handled by Android** | Not bridged (separate HID interface) |

What needs root or firmware changes:

- **Nothing in this fix.** The accessibility filter and the raw USB path both work with a normal APK, no root, no hidden APIs.
- A normal app cannot override system shortcuts. Android 16 QPR2 (API 36.1) adds a public `CAPTURE_KEYBOARD` permission with `setKeyboardCaptureEnabled(true)`, but that API does not exist on Android 13.
- Root or a custom ROM would only matter if you wanted to avoid the accessibility service or also capture power/volume keys. This project does not use root, device administration or hidden APIs.
- OEM firmware can add its own shortcut handling. Retroid firmware was not tested here; if a shortcut still opens an Android screen with the accessibility filter on, record it in the hardware validation table.

## Hardware note: Windows key on the GM326

Many gaming keyboards, including models in the GM326 family, have a **Windows key lock** (usually Fn+Win, sometimes a dedicated key or software lock) that disables the Windows key inside the keyboard itself, so the keyboard never sends the GUI bit. Try Fn+Win (or check the manual/LED) if Win still does nothing in USB direct mode. This is a keyboard feature, not a bridge bug.

## Test status

| Test | Type | Result |
| --- | --- | --- |
| Left GUI bit, Right GUI bit, Win+R report, all 8 modifiers at once (`BridgeCoreTest`) | Simulated (JVM) | Pass |
| Windows key mapping and Win+R, Alt+Tab, Ctrl+Shift+Esc, Alt+F4 through `SystemKeySource` (`SystemKeySourceTest`) | Simulated (JVM) | Pass |
| Combined NKRO bitmap with usages 0xE0..0xE7 maps to modifier byte (`HidDescriptorParserTest`) | Simulated (JVM) | Pass |
| Physical Win+R, Win+E, Win+D, Win+Tab, Alt+Tab, Alt+F4, Ctrl+C, Ctrl+V, Ctrl+Shift+Esc, Alt+Enter on GM326 → Retroid → Windows | Real hardware | **Pending** (see HARDWARE_VALIDATION.md, section H) |
| Geometry Dash tapping, holds and rapid taps after the change | Real hardware | **Pending** |

The unit tests prove the state and mapping logic. They do not prove the Retroid firmware, the GM326 or Windows behave as expected. No hardware result is invented here.
