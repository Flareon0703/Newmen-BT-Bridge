# Changelog

All notable changes to Newmen BT Bridge are listed here.

## 1.0.1 — 2026-12-23

Bug-fix release. **Automated checks passed; physical hardware validation of these fixes is pending** (see `docs/SHORTCUTS.md` and `docs/HARDWARE_VALIDATION.md`).

- Automated JVM tests: **64 tests** (5 AndroidKeyMapperTest, 9 BootReportTest, 20 BridgeCoreTest, 12 HidDescriptorParserTest, 7 LatencyTrackerTest, 7 SystemKeySourceTest, 4 UpdateParserTest), run for debug and release = 128 executions, 0 failures, 0 errors, 0 skipped.
- Release APK: `dist/NewmenBTBridge-v1.0.1.apk`, 1,965,384 bytes, SHA-256 `613adb56d5064124dbe008a5e128b0db4f51770f61c54f1d06768eafd3560e67`, versionCode 2, versionName 1.0.1, signed (APK Signature Scheme v2), zipaligned, R8-minified and resource-shrunk.

### Fixed

- **Windows key not forwarded in system-input fallback.** Android's `PhoneWindowManager` consumes Meta (GUI) key taps and combinations before a normal app receives them. The optional accessibility filter now passes external key events to the bridge and consumes them while the bridge runs, so the original `LWin`/`RWin` modifier bits and key events reach Windows. USB direct mode already forwarded the GUI bits unchanged (Android never sees the keys); that path is unchanged.
- **Alt+Tab opened the Android app switcher.** Root cause was the same: Android handled Alt+Tab before the app in system-input fallback. With the accessibility filter enabled, Alt+Tab key-down and key-up are consumed before Android shortcut handling and forwarded to Windows as `LAlt + Tab`. Without the accessibility filter, the limitation is documented: a normal app cannot receive Alt+Tab or Meta first on Android 13 without root or firmware changes.
- **Modifiers lost for combined NKRO bitmap descriptors.** `HidDescriptorParser` now maps bitmap usages `0xE0..0xE7` to the correct modifier byte bits, so Left/Right GUI and the other six modifiers survive when a keyboard's single bitmap includes modifiers (report-protocol fallback only; boot protocol was not affected).
- **Stuck/GUI modifier state verified in tests.** New JVM tests cover Left GUI, Right GUI, Win+R, all eight modifiers at once, Alt+Tab, Ctrl+Shift+Esc and Alt+F4 report generation.

### Added

- **Keyboard event inspector** on the Keyboard Tester screen: detected physical key, down/up state, modifier byte, generated HID report bytes, forwarding status, and banners that state when Android may be intercepting Win/Alt+Tab.
- **Shortcut compatibility report** on the Compatibility info screen for Win+R/E/D/Tab, Alt+Tab, Alt+F4, Ctrl+C, Ctrl+V, Ctrl+Shift+Esc and Alt+Enter, based on the active forwarding path.
- **Auto updates from GitHub Releases** (`Flareon0703/Newmen-BT-Bridge`): Settings → Updates, **Check for updates at launch** (default on), **Check now**, **Download and install**, **Release page**. The APK is downloaded over HTTPS and handed to Android's installer; nothing installs silently. New permissions: `INTERNET`, `REQUEST_INSTALL_PACKAGES`; `FileProvider` for the downloaded APK.
- Documentation: `docs/SHORTCUTS.md` with the root-cause analysis, AOSP behaviour, Android version limits and the hardware test protocol; updates to README, COMPATIBILITY, PERFORMANCE, LIMITATIONS, TROUBLESHOOTING, TESTING and HARDWARE_VALIDATION.

### Performance

The USB direct hot path is unchanged: same reader thread, same report path, no new buffer, queue, delay or polling. The accessibility consume decision and the event inspector run outside the USB reader path. The descriptor parser change runs once at open time. The last user-reported end-to-end median was 4.65 ms (v1.0.0); a v1.0.1 re-measurement on the same hardware is **pending** and is not claimed here.

### Known limitations at 1.0.1

- Physical validation of the shortcut fixes, auto update flow and latency baseline is outstanding.
- In system-input fallback without the accessibility filter, Android still handles Win and Alt+Tab itself (normal app limit, no root used).
- Android still handles power and volume keys; consumer/media keys remain unbridged.
- Some gaming keyboards, including GM326 family models, have a Fn+Win Windows-key lock inside the keyboard.
- 6-key rollover plus 8 modifiers; one host at a time; HID Device role must be exposed by firmware.

## 1.0.0 — 2026-12-23

First release. **Automated checks passed; hardware validation on a Retroid Pocket 4 Pro and Windows host is pending** (see `docs/HARDWARE_VALIDATION.md`).

### Added

- Raw USB HID keyboard capture without root: USB host permission, interface claim, boot protocol preferred, HID report descriptor parser fallback with 6KRO array and NKRO bitmap support, interrupt-IN reader thread, LED output forwarding.
- Bluetooth HID Device bridge: standard boot keyboard SDP record (`Newmen BT Bridge`, subclass keyboard, 63-byte report descriptor, report ID 0), registration with proxy/registration timeouts and backoff, automatic re-registration after loss.
- Zero-buffer forwarding path: report normalization, duplicate suppression, state tracking, same-thread `sendReport()`, one immediate retry plus delayed retries after send failure.
- Safe-state handling: clean-slate report on host connect, physical state resync after reconnect, release-all when the keyboard unplugs, when the bridge stops, on a manual Disconnect, and before switching to another host (best effort). A Bluetooth link drop or HID registration loss closes the HID connection; Windows clears its key state and the next connect starts from a clean slate.
- GD Gaming Mode: urgent-audio priority for the USB reader thread, screen-awake policy, mode toggle on the dashboard.
- Fallback system-input capture through foreground activity key events and an optional accessibility service.
- Device Manager: discoverable pairing for Windows, host scanning, pairing, connect/disconnect, saved hosts, reconnect previous host, auto-connect and auto-reconnect.
- Keyboard Tester: live pressed keys, modifiers, held-key count, event log with timestamps, source indicator, pipeline mirroring while the bridge runs.
- Performance Monitor: internal processing time (average, p50, p95, p99, worst over 4096 samples), delivery counters, link health, reset.
- Settings: startup behaviour, connection preferences, gaming preferences, screen-awake options, diagnostic logging, permissions overview, compatibility info.
- Compatibility info screen reporting device, USB host, Bluetooth adapter, HID Device role, USB capture state and host support notes.
- Dark gaming UI theme with adaptive wide layout for the Dashboard.
- JVM unit tests for the core state machine, HID descriptor parser, Android key mapping, boot reports, and latency statistics — 57 tests, 114 executions across debug and release variants, all passing.
- Release APK verified: R8-minified and resource-shrunk, 1,948,468 bytes, signed with APK Signature Scheme v2, zipaligned, package `com.newmen.btbridge` version 1.0.0 (`dist/NewmenBTBridge-v1.0.0.apk`, SHA-256 `6b273e5e712218f36bc5d9ac4a78a39614899654a226e13655cdfc9f73a24c46`).
- Documentation: install, pairing, troubleshooting, compatibility report, performance report and measurement method, testing, known limitations, architecture, hardware validation protocol.

### Fixed during the pre-release review pass

- Manual Disconnect now stays in force when Device Manager or Compatibility info is opened; only a bridge start, Connect, Pair or Reconnect previous re-enables auto-connect.
- USB device open, interface claim and control transfers moved off the main thread to the `usb-hid-control` worker, with bounded backoff retries (1.5, 3, 6, 12 s) after a failed open or claim.
- Release-all is also sent (best effort) before a host switch and before a manual Disconnect. Documentation and UI text corrected to match what happens on a Bluetooth link drop or registration loss.
- Android 9–11: Scan for PCs prompts for the location permission Android requires for Bluetooth discovery on those versions.
- System-input fallback consumes external key events before Compose controls can react to them.

### Known limitations at release

- Physical hardware validation is outstanding; see `docs/HARDWARE_VALIDATION.md`.
- 6 non-modifier keys plus 8 modifiers at once (standard Bluetooth boot keyboard limit).
- Consumer/media keys are not bridged.
- One active host at a time.
- HID Device role depends on firmware support.
