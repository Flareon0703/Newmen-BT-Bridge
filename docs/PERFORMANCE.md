# Performance report and measurement method

This report is honest about what has been measured and what has not.

- **Measured:** internal processing time in the app's unit tests and (on device) in the Performance Monitor. Internal processing is the time from "USB report received" to "Bluetooth `sendReport()` returned".
- **User-reported baseline (version 1.0.0):** median end-to-end latency 4.65 ms, reported by the user from real GM326 → Retroid Pocket 4 Pro → Windows use. The measurement method for that figure was not recorded with it. It is kept here as the baseline to compare against; it is not an author measurement.
- **Version 1.0.1 (this build):** end-to-end and internal latency **not yet re-measured on physical hardware**. The build machine had no device. The input path and its hot-path work are unchanged (see below); the 1.0.1 changes add no delays, queues, buffers, polling or debounce. A new measurement is **pending** and must use the same method as the 4.65 ms baseline.
- **Not yet measured on physical hardware:** end-to-end latency from key press on the GM326 to the reaction on the Windows screen. **No new end-to-end numbers are claimed.**

Zero latency is impossible. The goal of GD Gaming Mode is the lowest practical latency on this platform.

## Where latency comes from

| Stage | Source | Controlled by the app? |
| --- | --- | --- |
| Keyboard | Key matrix scan and USB report interval (typically 1–8 ms; gaming keyboards often 1 ms) | No |
| USB transport and Android USB stack | Host controller schedule, interrupt transfer completion, thread wake-up | Partly: reader thread priority (GD mode), no extra waits |
| App processing | Report copy, normalisation, state compare, Binder call into `BluetoothHidDevice.sendReport` | Yes: no queue, no buffer, no smoothing, no debounce |
| Bluetooth stack | HID over L2CAP scheduling, link connection interval, retransmissions, radio contention (for example A2DP audio) | No |
| Windows | HID driver, input queue, game frame timing | No |

## What the app does to minimise latency

- **Raw USB, not Android input pipeline.** Reads HID interrupt-IN reports directly with `UsbRequest`. There is no Activity, View, IME or accessibility hop in raw mode.
- **Same-thread send.** The reader thread that receives the USB report calls `BluetoothHidDevice.sendReport` itself. There is no hand-off queue, no handler post, no channel, no buffer.
- **No artificial timing.** No debounce, smoothing, batching, or polling interval. A report that changes the key state is forwarded at once.
- **Minimal hot-path work.** One 8-byte normalisation, one `contentEquals` against the last acknowledged state, a few integer counters, and the Binder call. Duplicate reports (identical bytes) are dropped before any state change is counted.
- **Boot protocol first.** An 8-byte boot report has a fixed layout; no descriptor parsing on the hot path. Descriptor parsing happens once at open time only if boot protocol is refused.
- **No logging on the hot path.** Diagnostic logging only records connection and error events, never per-key data.
- **GD Gaming Mode.** Sets the USB reader thread to `THREAD_PRIORITY_URGENT_AUDIO` and keeps the screen on. The report path itself is identical in Normal mode.
- **Fast failure recovery.** If `sendReport` returns false, one immediate retry happens on the same thread, then the physical state is retried up to 5 times at 40 ms intervals on the main thread. The host's last acknowledged state is kept, so no key event is lost silently.

## What the app cannot remove

- USB polling interval of the keyboard and USB host scheduling.
- Bluetooth connection interval, packetisation, retransmission and radio contention.
- Windows HID processing and display latency.
- Android scheduling of any foreground service.

## Internal processing measurement (in-app)

**Definition:** `t1 − t0`, where `t0 = System.nanoTime()` immediately after `UsbRequest.requestWait()` returns a completed input report, and `t1 = System.nanoTime()` immediately after `BluetoothHidDevice.sendReport()` returns on the same thread.

- Stored in `LatencyTracker`: 4096-sample ring buffer of nanoseconds.
- Reported: sample count, average, p50, p95, p99, worst, and total recorded.
- Recorded only for successful regular reports. Resync, clean-slate and release-all reports are not counted.
- It is also recorded in system-input fallback mode, measured from the Android key event to `sendReport()` return.

**This is not end-to-end latency.** It excludes the keyboard, USB polling, Bluetooth air time and Windows. Expect end-to-end latency to be clearly higher.

### Automated benchmark of the core

The build runs JVM unit tests that push 1000 state changes (500 rapid Space taps) through `BridgeCore` and check that none are dropped, coalesced, or duplicated. Those tests measure correctness, not timing; JVM timing on a desktop CPU is not representative of the handheld and is not published as a performance figure.

### Results

| Metric | Version 1.0.0 baseline | Version 1.0.1 result |
| --- | --- | --- |
| End-to-end median (user report) | **4.65 ms** (method not recorded) | **Pending re-measurement** |
| End-to-end p95 / p99 / max | Not recorded | **Pending** |
| Dropped input events | Not recorded | **Pending**; in-app send failures and malformed counters should be 0 |
| Connection interruptions | Not recorded | **Pending** |
| Internal processing on Retroid Pocket 4 Pro | **Pending hardware validation** | **Pending hardware validation** |

### Effect of the version 1.0.1 changes on the input path

- **USB direct hot path: unchanged.** `UsbRawManager` still reads the interrupt-IN report and calls `BridgeEngine.onRawReport` → `BridgeCore.submit` → `sendReport` on the same reader thread. No new work, copy, allocation or wait was added. The new event inspector only reads the existing trace stream when the Keyboard Tester screen is open.
- **Descriptor parser change:** runs once at USB open time, not per report. A combined NKRO bitmap with usages up to 0xE7 now loops over at most 256 bits instead of 232 (about 24 extra bit tests, once, at connect).
- **Accessibility consume decision:** one boolean check per external system key event in the fallback path only; no effect in USB direct mode.
- **Latency tracker and counters:** unchanged.

So the design goal is to keep the reported 4.65 ms baseline. This is **not yet confirmed by a new measurement**; the re-measurement must follow the method below so the numbers are comparable, and the result must be recorded before any latency claim is made for 1.0.1.

## End-to-end measurement method (pending hardware validation)

Use one of these methods and record which one was used.

### Method A: high-speed camera (no extra hardware)

1. Place the GM326 and the Windows screen in one camera frame. Use a phone or camera with slow-motion recording at 240 fps (4.17 ms per frame) or 480 fps (2.08 ms per frame), fixed frame rate, fixed focus, good light.
2. Film single Space presses and Geometry Dash taps, one press per recording, at least 30 presses.
3. In each recording, find the frame where the keycap bottoms out (or the key's own LED changes) and the first frame where the Windows screen or game visibly responds.
4. Multiply the frame difference by the frame duration. Repeat for the same keyboard wired directly to the PC as a baseline.
5. Report median, p95 and worst for both paths. The difference between the bridge path and the wired baseline estimates the bridge's added latency; camera resolution and display latency apply equally to both.

Limits: film frame rate limits resolution; OLED/LCD response and game frame time add noise; use the same camera settings for both paths.

### Method B: external hardware probe (better resolution)

1. Use a microcontroller board (for example Raspberry Pi Pico or Arduino) as a USB host for the keyboard? That measures the keyboard only, not the bridge. To include the bridge, measure at the two ends:
   - Probe the USB D+/D− or the keyboard's LED/switch line to timestamp the key event electrically.
   - On the Windows PC, timestamp the HID report with a low-level keyboard hook (`WH_KEYBOARD_LL`) or a small script reading raw input, synchronized to the same clock (for example the microcontroller sends a sync pulse over serial).
2. Run 100 or more taps at a fixed interval and compute median, p95, p99 and worst.
3. Repeat with the keyboard wired directly to the PC.

Limits: electrical probing of the keyboard may void its warranty; a PC-side hook timestamp is still inside Windows, not the display.

### Method C: two-host comparison in gameplay

Not a latency measurement. Play the same level with the keyboard wired to the PC and through the bridge, and record hit rate on timing-critical sections over several attempts. Useful as a sanity check alongside A or B, not as a number.

## Test conditions to record

- Retroid firmware build, Android version, app version.
- Keyboard model, its USB report rate if known.
- Windows version/build, Bluetooth adapter model and version.
- Distance between handheld and PC, obstacles, nearby 2.4 GHz traffic.
- Other active Bluetooth devices (A2DP audio, mice), power plan, screen refresh rate.
- Game frame rate limit / FPS setting in Geometry Dash.
- App mode (GD Gaming Mode on/off).
- Performance Monitor counters after the run: samples, p50, p95, p99, worst, send failures, disconnects, overflow keys.

## Interpreting the Performance Monitor

- **Low internal processing (tens to hundreds of microseconds is expected on a modern SoC) with slow-feeling gameplay** means the delay is outside the app: Bluetooth air time, radio contention, or Windows. Try a closer position, a different Bluetooth adapter, fewer active Bluetooth devices.
- **Large internal processing spikes** mean CPU contention or Binder stalls. Close background apps, keep the handler cool, keep GD Gaming Mode on.
- **Send failures or disconnects** point to link problems, not processing. See [TROUBLESHOOTING.md](TROUBLESHOOTING.md).
- **Overflow keys** mean more than six non-modifier keys were held at once. Normal typing and Geometry Dash tapping stay far below this.
