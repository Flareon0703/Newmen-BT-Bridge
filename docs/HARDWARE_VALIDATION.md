# Hardware validation protocol

Status of version 1.0.1: **automated checks passed; physical validation pending.** The build machine had no Retroid Pocket 4 Pro and no Bluetooth host, so nothing below has been run on real hardware yet. This page is the exact protocol to complete it. Record results in the table at the end and open an issue or pull request with the filled table.

## Equipment

- Retroid Pocket 4 Pro, Android 13 (note the firmware build number from **Settings → About device**).
- Newmen GM326 wired keyboard plus a working USB-C OTG adapter.
- Windows 10 or 11 PC with Bluetooth enabled and no other Bluetooth audio devices active during latency tests.
- The release APK `NewmenBTBridge-v1.0.1.apk`.

## A. Install and permissions

| # | Step | Expected | Result |
| --- | --- | --- | --- |
| A1 | Install the APK on the Retroid and open it. | Dashboard shows, dark theme, no crash. | |
| A2 | Tap **Grant** on the banner and allow Nearby devices (and Notifications if offered). | Banner disappears; Bluetooth HID card moves to Starting / Ready. | |
| A3 | Open **Settings → Compatibility info**. | Device name, Android 13 (API 33), USB host Supported, Bluetooth adapter On, HID Device role shown. | |
| A4 | Note the **HID Device role** state and message. | `Ready` on a working firmware. `Not available` means the firmware lacks the HID Device profile. | |

If A4 is not `Ready` after a Bluetooth off/on cycle and a reboot, stop here and record the firmware build number and the exact message.

## B. USB keyboard detection and raw capture

| # | Step | Expected | Result |
| --- | --- | --- | --- |
| B1 | Plug the GM326 into the Retroid through the OTG adapter. | Android USB dialog appears (or the dashboard shows the keyboard under USB keyboard). | |
| B2 | Accept the USB access dialog. | Raw capture becomes active when the bridge starts. | |
| B3 | Start the bridge (Start bridge or automatic start). | Dashboard shows Bridge active, input source USB direct (raw HID), raw USB Streaming with protocol name. | |
| B4 | Open **Keyboard Tester** and press A, Z, Shift, Space, arrows, F1–F12, numpad. | Pressed keys, modifiers and event log update immediately. Held keys appear at once; releases clear. | |
| B5 | Press and hold a key for 3 s, then release. | Key shows as held the whole time, clears on release, no repeats logged. | |
| B6 | Hold Shift + A + B + C + D + E + F simultaneously (if the keyboard allows). | All appear in one report. A 7th key is ignored (6-key limit). | |
| B7 | Unplug the keyboard while keys are held. | Keys clear, dashboard reports USB raw ended and falls back to system input. | |
| B8 | Replug the keyboard. | Raw capture returns (accept the dialog if asked again); input source returns to USB direct. | |

## C. Bluetooth HID registration, pairing and Windows recognition

| # | Step | Expected | Result |
| --- | --- | --- | --- |
| C1 | Open **Device Manager**. | HID Device service shows **Ready**; Visible as shows the handheld Bluetooth name. | |
| C2 | Tap **Make discoverable** and accept. | System dialog closes, countdown text appears. | |
| C3 | On Windows: **Settings → Bluetooth & devices → Add device → Bluetooth**, select the handheld. | Handheld appears in the list; pairing prompt appears. | |
| C4 | Accept the pairing request on the Retroid. | Device Manager shows Active host CONNECTED. | |
| C5 | On Windows open Device Manager → Keyboards. | A standard HID Keyboard Device appears (no warning icon, no driver install). | |
| C6 | Open Notepad and type `The quick brown fox 123`. | Exact text appears, no missing or swapped keys. | |
| C7 | Press Shift, Ctrl, Alt and the Windows key combinations (e.g. Win+R). | Modifiers work. | |
| C8 | Press Caps Lock and check the keyboard LED. | Caps Lock toggles in Windows; the LED updates when raw USB capture is active. | |
| C9 | Check **Settings → Bluetooth & devices** in Windows for the device name. | Handheld is listed; no companion software needed. | |

## D. Geometry Dash and latency

| # | Step | Expected | Result |
| --- | --- | --- | --- |
| D1 | Start the bridge with **GD Gaming Mode** on. | Dashboard pill shows GD GAMING; screen stays awake. | |
| D2 | On Windows launch Geometry Dash and bind the jump key to Space (or the key you use). | Menu navigates with keys from the GM326. | |
| D3 | Play several levels, including rapid tap sections (for example Stereo Madness, Dash, or any wave section). | Every tap registers; no missed jumps, no double jumps, no stuck hold. | |
| D4 | Hold a key for a long hold (ship/ball sections). | Hold stays active until release; releases immediately. | |
| D5 | Open **Performance Monitor** during play. | Samples increase; record average, p50, p95, p99, max internal processing. | |
| D6 | Note dropped/failed/overflow counters. | Send failures 0, malformed 0, rollover 0, overflow 0 for normal play. | |
| D7 | Switch GD Mode off and compare feel and statistics. | Same forwarding path; priority and screen policy differ. | |
| D8 | Measure end-to-end latency with the method in [PERFORMANCE.md](PERFORMANCE.md) (optional but recommended: 120/240/480 fps camera or an Arduino/PC-side probe). | Record method and measured numbers; never mix them with the internal figure. | |

## E. Reliability and recovery

| # | Step | Expected | Result |
| --- | --- | --- | --- |
| E1 | Unplug the USB keyboard while holding a key in Notepad. | Key releases on Windows; nothing sticks. | |
| E2 | Turn Bluetooth off on the Retroid while keys are held, then on again. | Host disconnects, keys release, bridge re-registers and auto-reconnects. | |
| E3 | Restart Windows while the bridge runs. | Bridge keeps retrying; reconnect after Windows boots (may need Reconnect previous). | |
| E4 | Restart the Retroid. | After boot, open the app (or plug the keyboard if it was attached); bridge starts, reconnects to the saved host. | |
| E5 | Stop the bridge. | Release-all sent; host disconnected; HID unregistered; notification gone. | |
| E6 | Press **Disconnect** in Device Manager. | Host disconnects and does not auto-reconnect until you tap Connect / Reconnect previous. | |
| E7 | Run a 20-minute session in GD mode with mixed typing and tapping. | No disconnect, no stuck key, counters clean. Record uptime and disconnect count. | |
| E8 | Put the keyboard in a state with all keys released, background the app with the accessibility fallback on, and use another app. | Fallback keys still arrive on Windows while the accessibility service is enabled. | |
| E9 | Switch to a second paired host (another PC/phone). | First host disconnects cleanly, second connects and receives keys. | |

## F. Fallback path

| # | Step | Expected | Result |
| --- | --- | --- | --- |
| F1 | Stop the bridge, open Keyboard Tester, press keys. | Foreground capture shows key presses. | |
| F2 | Enable the accessibility service, press the Home/Recents button so the app is not in front, then press keys with the bridge running. | Keys arrive on Windows through the accessibility fallback; app is not required in front. | |
| F3 | Disable the accessibility service and repeat. | Fallback only works while the app is visible; dashboard warns about this. | |

## H. Shortcuts and modifiers (version 1.0.1 fixes)

Run this in USB direct mode and in system-input fallback with the accessibility filter on. Record which mode was active (Keyboard Tester shows it).

| # | Step | Expected | Result |
| --- | --- | --- | --- |
| H1 | In Keyboard Tester, press Left Win and Right Win. | `LWin` / `RWin` appear; `mods 08` / `mods 80`; HID report shows the modifier byte; status "Sent to host". | |
| H2 | On Windows: Win+R. | Windows Run dialog opens. Android does not open an app switcher or search. | |
| H3 | Win+E, Win+D, Win+Tab. | Explorer / Show desktop / Task view respond in Windows only. | |
| H4 | Alt+Tab (hold Alt, tap Tab, release). | Windows switches apps. The Retroid does **not** show its app switcher. | |
| H5 | Alt+F4, Alt+Enter, Ctrl+C, Ctrl+V. | The Windows application reacts as with a directly wired keyboard. | |
| H6 | Ctrl+Shift+Esc. | Windows Task Manager opens. | |
| H7 | Hold Shift+A+B+C+D+E+F, release one at a time. | Each key-up is sent; no stuck modifiers. | |
| H8 | Press and release both Shift, Ctrl, Alt and GUI keys in turn while typing. | No stuck modifier; modifier byte returns to 00. | |
| H9 | If Win still fails in USB direct mode, try Fn+Win on the GM326. | Keyboard Windows-key lock released; Win reaches Windows. | |
| H10 | Repeat the Geometry Dash taps and holds from section D after the shortcut tests. | Same reliability as 1.0.0; record the 1.0.1 end-to-end numbers next to the 4.65 ms baseline. | |

## I. Auto update

| # | Step | Expected | Result |
| --- | --- | --- | --- |
| I1 | Open Settings → Updates and tap Check now. | "Latest release" shows the newest GitHub release tag. On 1.0.1, if the current release is the latest, it says no newer version. | |
| I2 | Publish or use a test release newer than the installed version, then tap Check now. | Version is shown as available. | |
| I3 | Tap Download and install. | APK downloads from GitHub; Android asks to allow "Install unknown apps" the first time; then the system installer opens. | |
| I4 | Turn off "Check for updates at launch", restart the app. | No automatic update request; Check now still works. | |

## G. Extended operation

| # | Step | Expected | Result |
| --- | --- | --- | --- |
| G1 | Leave the bridge running for 2 hours with the screen on (GD mode), typing occasionally. | No crash, no disconnect, no memory growth issue visible in Android Settings → Apps. | |
| G2 | Check battery drain over 30 minutes idle. | Record percentage. | |

## Results template

```
Device: Retroid Pocket 4 Pro
Firmware build: (Settings > About device > Build number)
Android version: 13 (API 33)
Host: Windows (version/build)
Bluetooth adapter on PC: (model/version)
Keyboard: Newmen GM326, VID:PID (from dashboard)
App: Newmen BT Bridge 1.0.1

Failed or unexpected steps:
(step id, what happened, exact message from Compatibility info / diagnostics)

Internal processing stats (Performance Monitor after D5):
avg / p50 / p95 / p99 / max, samples, send failures, disconnects, reconnects

End-to-end latency (if measured):
method, number of samples, median, p95, worst
```

Send the filled template in a GitHub issue titled "Hardware validation: Retroid Pocket 4 Pro firmware <build>".
