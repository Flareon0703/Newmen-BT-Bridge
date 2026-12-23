# Troubleshooting

Check the dashboard diagnostics card first. **Settings → Compatibility info** shows the live state of every capability.

## Bluetooth HID

### "HID Device role: Not available" or "HID Device service did not respond"

The firmware did not expose Android's HID Device profile.

1. Toggle Bluetooth off and on, then reopen the app.
2. Reboot the handheld.
3. Check for a system update on the Retroid.
4. Some ROMs disable the profile with the system property `bluetooth.profile.hid.device.enabled=false`. Without root the app cannot change it.
5. Report the firmware build number so it can be added to the compatibility report.

### "HID registration timed out" or registration keeps retrying

The stack accepted the proxy but did not confirm the SDP registration.

1. Tap **Stop bridge**, wait 5 seconds, tap **Start bridge**.
2. Remove the handheld from Windows Bluetooth settings, then pair again.
3. Toggle Bluetooth off and on.
4. If it never registers, the firmware is likely missing the HID Device role (see above).

### "HID registration was lost; registering again…"

Android unregisters HID apps that drop below foreground importance, and some firmwares drop the registration when system Bluetooth settings open. The bridge uses a foreground service and re-registers by itself. If it happens repeatedly:

- Make sure the bridge notification is visible (allow notifications).
- Do not open Android's Bluetooth settings while bridging; use **Make discoverable** and **Scan for PCs** in Device Manager instead.
- Check battery optimisation: Settings → Apps → Newmen BT Bridge → Battery → **Unrestricted**.

### "Nearby devices permission is required"

Tap **Grant** on the dashboard banner, or **Settings → Permissions & system access → Grant permissions**. If Android no longer shows the dialog, open **App system settings → Permissions → Nearby devices → Allow**.

## USB keyboard

### The keyboard is not detected

- Use an OTG adapter that supports data (not charge-only).
- Some keyboards need more power than the handheld supplies. Try a powered USB hub or a different cable/adapter.
- Unplug and replug. Android shows a USB access dialog; accept it.
- Check **Settings → Compatibility info → External keyboards**. If Android lists the keyboard but the app shows no raw capture, the keyboard is detected but its HID interface is not usable directly.

### "Raw USB capture failed" / fallback active

The app could not claim the keyboard's HID interface. The bridge falls back to Android key events.

- Keep the app in the foreground, or enable the accessibility fallback in **Settings → Permissions & system access → Accessibility settings → Newmen BT Bridge → On**. The accessibility service sees hardware keys from any app. While the bridge runs it consumes external keys after forwarding, so Android does not react to them (Alt+Tab no longer opens the Android app switcher, Win no longer triggers an Android action). It does not store or log key identities.
- Without the accessibility service, Android's own dispatcher handles **Alt+Tab** (recents) and the **Windows/Meta key** before the app receives them. That is an Android limitation, not a bridge bug: a normal app cannot receive those keys first on Android 13 without root. Use USB direct mode or enable the accessibility fallback. See [SHORTCUTS.md](SHORTCUTS.md).
- Retry raw capture with **Retry** on the dashboard banner, or unplug and replug the keyboard.
- If the bridge runs in system-input fallback and you want the primary path, check **Keyboard Tester**: an intercepted shortcut never appears in the event inspector; the banner tells you if the accessibility filter is off.

### The Windows key does nothing

1. Check the active input source on the dashboard and Keyboard Tester. In USB direct mode the GUI modifier bits are forwarded unchanged. In system-input fallback, enable the accessibility service (see above) so Android does not consume the Meta key.
2. Check the keyboard itself: many gaming keyboards (GM326 family included) have a Windows key lock, usually **Fn+Win**, that disables the Windows key inside the keyboard. Test the key while the keyboard is wired to a PC or check the manual/LED.
3. Open Keyboard Tester and press Win. If `LWin` or `RWin` appears with `mods 08` or `mods 80` and the event shows "Sent to host", the bridge is forwarding it.

### Raw USB capture is active but the Keyboard Tester shows nothing

In USB direct mode Android's keyboard driver is detached, so Android receives no key events at all. Open **Newmen BT Bridge → Keyboard Tester**; while the bridge runs, it mirrors the bridge pipeline, so it shows exactly what Bluetooth receives. If keys appear there but not on Windows, the problem is on the Bluetooth/Windows side.

### Alt+Tab or Win opens an Android screen instead of Windows

This means the keys are going through Android's input system (system-input fallback) without the accessibility filter, or another USB interface of the keyboard is still visible to Android. Do this:

1. Enable the accessibility fallback in **Settings → Permissions & system access → Accessibility settings → Newmen BT Bridge → On**. While the bridge runs, the service consumes external keys before Android's shortcut handler and forwards them to Windows.
2. Prefer USB direct mode: check the dashboard says input source **USB direct (raw HID)**.
3. If USB direct is active and Android still reacts, a second keyboard interface is probably still attached to Android. Use the event inspector to confirm which events arrive, and record the keyboard's USB interfaces for the compatibility report.

See [SHORTCUTS.md](SHORTCUTS.md) for the full explanation and Android version limits.

### Keys do not work in system-input fallback while the bridge is in the background

Foreground activity capture only works while the app is visible. Enable the accessibility service as above.

## Windows side

### Windows does not list the handheld

- Tap **Make discoverable** again and retry within 5 minutes.
- Make sure Bluetooth is on for both devices and the handheld is not already connected to another host (only one host at a time).
- On Windows: **Settings → Bluetooth & devices → Add device → Bluetooth**.

### Windows paired but reports "Driver unavailable" or shows no keyboard

- In Windows **Device Manager**, look under **Keyboards** and **Bluetooth**.
- Remove the handheld in Windows Bluetooth settings. On the Retroid stop and start the bridge, tap **Make discoverable**, and pair again.
- Install no third-party driver: the device is a standard HID keyboard.

### Keys stick on Windows

The bridge sends a release-all report when the USB keyboard unplugs, when the bridge stops, when you tap Disconnect, and before switching to another host (best effort). If the Bluetooth link drops, Bluetooth is turned off, or the app is force-stopped, Android closes the HID connection and Windows clears its key state; the bridge sends a fresh clean-slate report on the next connect. If Windows still shows a stuck key after an abnormal event, tap the stuck key once on the Windows keyboard, or turn the handheld's Bluetooth off and on to clear the HID state. Report the exact sequence so it can be reproduced and fixed.

### Keys press with a delay or drop during Geometry Dash

- Use **GD Gaming Mode**.
- Keep the handheld close to the PC and clear of USB 3.0 hubs and metal obstructions.
- On the PC, use a Bluetooth adapter that supports at least Bluetooth 4.0 (5.0 is better); avoid adapters behind a hub.
- Close other Bluetooth audio devices during play; A2DP audio competes for radio time.
- Check **Performance Monitor**: if internal processing is low but the game feels slow, the delay is in Bluetooth air time or Windows. See [PERFORMANCE.md](PERFORMANCE.md).

## Bridge behaviour

### The bridge does not start automatically

Automatic start needs: Nearby devices permission, Bluetooth on, an attached USB keyboard, and **Start bridge at launch** or **Start when the keyboard attaches** enabled in Settings. Otherwise tap **Start bridge**.

### Bridge stops when the screen turns off

In GD Gaming Mode the screen stays awake by default. In Normal mode enable **Keep the screen awake in any mode**, or set Android battery usage to **Unrestricted**.

### No ongoing notification

Allow notifications for the app (Android 13+). The bridge still runs without it, but the notification is the only Android-required indicator that the foreground service is active.

### After a Windows restart

The bridge reconnects automatically when the link drops (default). If it does not, open **Device Manager → Reconnect previous**. Windows also needs the handheld's HID record; if Windows forgot the pairing, pair again.
