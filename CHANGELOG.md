# Changelog

All notable changes to Newmen BT Bridge are listed here.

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
