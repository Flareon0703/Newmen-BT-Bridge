# Pair and connect a host

One host is active at a time. Windows 10 and 11 are the primary targets; Android, iPadOS and other Bluetooth HID hosts work the same way when they accept a standard keyboard.

## Before you pair

1. Plug the Newmen GM326 into the Retroid.
2. Open **Newmen BT Bridge**.
3. Open **Device Manager**. Wait until **HID Device service** shows **Ready**.
4. Note the name under **Visible as**. Windows shows this Bluetooth name for the handheld. It is the Retroid's Bluetooth adapter name, not the app name.

## Method A: pair from Windows (recommended)

1. In **Device Manager**, tap **Make discoverable** and accept the Android dialog. The handheld is discoverable for about 5 minutes.
2. On Windows 10/11 open **Settings → Bluetooth & devices → Add device → Bluetooth**.
3. Select the handheld name shown under **Visible as**.
4. Windows may show a pairing code. Accept the pairing request on the Retroid.
5. Keep the app open until Windows finishes. When pairing completes, the bridge connects to Windows automatically and the **Active host** card shows **CONNECTED**.
6. Press a key in Notepad and in Geometry Dash to check.

If Windows cannot find the handheld, tap **Make discoverable** again and retry. Do not open Android's system Bluetooth settings while the bridge is registered; several firmwares drop the HID registration when that screen opens. The app re-registers by itself in that case.

## Method B: pair from the handheld

1. On Windows open **Settings → Bluetooth & devices → Add device → Bluetooth** and leave that window open, or put the PC in pairing mode.
2. On the Retroid, **Device Manager → Nearby hosts → Scan for PCs** (requires Bluetooth scan permission; on Android 11 and lower the app prompts for location permission here, because Android requires it for Bluetooth scanning).
3. Tap **Pair** on the PC. Confirm the pairing code on both sides. Windows must also accept the device.
4. The app connects automatically after pairing. If not, tap **Connect** on the saved host.

## Reconnect later

- **Automatic:** with **Connect to previous host** on (default), the bridge connects to the saved host when it starts. With **Reconnect if the link drops** on (default), it retries with increasing delays after a link drop, for example after a Windows restart.
- **Manual:** open **Device Manager → Saved hosts** and tap **Connect**, or **Reconnect previous**. On the dashboard, **Host → Connect** does the same.
- **Windows side:** clicking the handheld in Windows Bluetooth settings also opens the link while the bridge is running.

## Disconnect and switch hosts

- **Disconnect:** **Device Manager → Active host → Disconnect**. The bridge stays registered but does not auto-connect again until you connect, tap **Reconnect previous**, or restart the bridge.
- **Switch host:** pair the second host, then tap **Connect** on it in **Saved hosts**. The bridge disconnects the first host first and releases its keys.
- **Stop the bridge:** **Stop bridge** on the dashboard sends a release-all report to the host, disconnects it, and unregisters the HID keyboard.

## Removing a host (Windows)

1. On Windows open **Settings → Bluetooth & devices**.
2. Select the handheld and choose **Remove device**.
3. On the Retroid open **Device Manager**; the removed host disappears from **Saved hosts** after the next refresh. If it still shows, switch the Bluetooth adapter off and on, or restart the app.
4. Pair again from scratch.

Windows caches the HID report descriptor and SDP record from the first pairing. If a later app version ever changes the descriptor, remove the handheld on Windows and pair again.

## Other hosts

- **Android phone/tablet:** pair from the Android device's Bluetooth settings, or scan and pair from the handheld. Accept both prompts. Android usually connects immediately.
- **iPadOS:** pair from **Settings → Bluetooth** on the iPad. The handheld shows as a standard keyboard. The Windows/Command key may not match Apple's layout.
- **macOS / Linux / ChromeOS:** pair as a standard Bluetooth keyboard. Not tested by the author yet; report results if you try it.

## What the host sees

- Device class: keyboard (minor class 0x40, `SUBCLASS1_KEYBOARD`).
- SDP name: `Newmen BT Bridge`. Windows shows the adapter name in most places.
- One input report, report ID 0: 8-byte boot keyboard report (modifier byte, reserved byte, up to six key usages).
- One output report: 5 LED bits (Num Lock, Caps Lock, Scroll Lock, Compose, Kana). LED updates are forwarded to the USB keyboard when it is in raw USB mode.
