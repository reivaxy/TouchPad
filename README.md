# TouchPad

An Android 9+ (API 28+) phone acting as a standard Bluetooth HID mouse for a Windows laptop or MacBook. No companion app, network connection, location permission, or root access is needed.

## Connect

1. Install and open the app on a physical Android phone.
2. On Android 12+, allow **Nearby devices**. On older Android versions, Bluetooth permissions are granted at install time. Turn on Bluetooth when prompted.
3. Wait for the mouse service to show **Ready**, then tap **Pair laptop** and approve the Android discoverability prompt. The phone is visible for 120 seconds.
4. On Windows, open **Settings → Bluetooth & devices → Add device → Bluetooth**. On macOS, open **System Settings → Bluetooth** (System Preferences on older releases).
5. Select the **phone's Bluetooth name**; it is not necessarily “TouchPad”. Confirm the matching pairing code on both devices if requested.
6. If the laptop does not automatically connect, expand **Paired devices** in TouchPad and tap **Connect** beside the laptop. Pairing and connecting are separate steps.

Keep TouchPad open while controlling the laptop. The screen stays awake. Leaving the app disconnects and unregisters the HID mouse; reopen it and reconnect to resume. Pairing remains saved by Android. Only one host is controlled at a time.

### Connection walkthrough

These screenshots show the actual app UI with sample connection states and fictional laptop details. Android permission/discoverability dialogs and desktop Bluetooth settings vary by OS version; they are not pictured.

**1. Allow Bluetooth access.** Tap **Allow Bluetooth**, accept **Nearby devices** on Android 12+, and turn on Bluetooth if prompted.

<img src="docs/screenshots/01-bluetooth-permission.png" alt="TouchPad before permission is granted, showing the Allow Bluetooth button" width="900">

**2. Make the phone discoverable.** Once the service says **Ready**, tap **Pair laptop** and approve discoverability. Within 120 seconds, open Bluetooth settings on your computer:

- **Windows:** Settings → Bluetooth & devices → Add device → Bluetooth.
- **macOS:** System Settings → Bluetooth.

Select your **phone's Bluetooth name** on the computer and confirm matching pairing codes on both devices if requested.

<img src="docs/screenshots/02-pair-laptop.png" alt="TouchPad ready to pair, showing Pair laptop and desktop Bluetooth instructions" width="900">

**3. Connect to the paired computer.** If pairing does not connect automatically, tap **Paired devices**, scroll if necessary, and tap **Connect** beside your laptop. For later sessions, use this list without pairing again.

<img src="docs/screenshots/03-paired-devices.png" alt="Expanded paired devices list with a fictional My laptop entry and its Connect button" width="900">

**4. Use the touchpad.** When connected, the entire display becomes the touch surface. Move one finger to move the pointer, tap to click, or move two fingers to scroll. Use Android **Back** to disconnect.

<img src="docs/screenshots/04-connected-touchpad.png" alt="Full-display landscape touchpad showing Connected to My laptop and gesture hints" width="900">

## Landscape touchpad

The app uses landscape orientation (either landscape direction). Once connected, the **entire display** becomes the touchpad, with no control panels or reserved text areas. Status/navigation bars are hidden; a system edge swipe temporarily reveals them. The connection status and gesture hints are painted directly on the touch surface: tapping or swiping over the text works exactly like touching anywhere else.

Left/right movement follows the landscape screen's horizontal axis; up/down and two-finger vertical scrolling follow its vertical axis. Android rotates the input coordinates with the display, so no portrait-axis swap is needed. Rotating between landscape directions keeps the Bluetooth registration alive and cancels any active drag safely.

Use Android **Back** (reveal system navigation with an edge swipe if needed) to disconnect and return to pairing/settings. Pointer-speed and natural-scrolling settings remain on the disconnected screen. The app still sends relative mouse movement; it does not map touch positions to absolute laptop-screen positions.

## Gestures

| Gesture | Result |
| --- | --- |
| Move one finger | Relative pointer movement |
| Short one-finger tap | Left click |
| Two short taps | Double click |
| Tap, then immediately touch again and hold/move | Hold left button and drag; lift to release |
| Move two fingers vertically | Wheel scrolling |
| Short two-finger tap | Right click |

An adjustable pointer-speed slider and natural-scrolling toggle are available before connecting. Preferences survive app restarts. Cancelling a gesture, disconnecting, or leaving the app releases held buttons.

To drag: **tap once and lift, then touch again within 300 ms and keep that second touch down while moving**. The second touch may land nearby rather than on exactly the same pixel. Moving starts the drag immediately; holding still activates it after 150 ms. Lifting the second touch releases the left button. Two taps with both touches lifted remain a normal double click, not a locked drag.

For **moving a window**, first position the laptop pointer on its draggable title bar. For **resizing**, position it on a resizable edge/corner and wait for the laptop's resize cursor, then perform the same tap-and-hold gesture. A maximized/fullscreen or fixed-size window may not be resizable until restored.

The first tap is held pending for approximately 300 ms. If the second touch becomes a drag, the laptop receives just **one press → held movement → release**, not a click followed by another press (which can maximize a title bar or trigger another double-click action). Two completed taps produce a normal double click; a lone tap clicks when the recognition window expires. This intentionally adds a short delay to single clicks, not to pointer movement or an active drag.

This emulates a **mouse**, not a Windows Precision Touchpad or Apple Magic Trackpad. OS-specific multitouch gestures and horizontal scrolling are not implemented. Wheel direction can also depend on the laptop's mouse settings. Boot mouse protocol supports movement/clicks but not wheel scrolling.

## Compatibility and troubleshooting

### Input latency

- Touch input requests unbuffered Android delivery rather than waiting for display-frame batching.
- Historical movement samples delivered together are merged into their net displacement and sent before the same input event returns. Movement has no added timer/frame delay; button presses/releases remain ordered, and large movement is split without losing distance. Single taps use the recognition delay described above to avoid accidental double-click actions during window dragging.
- The pointer movement dead zone is capped at 3 dp to reduce the delay before the pointer starts moving. Tap jitter and double-tap spacing use separate Android touch tolerances so responsive movement does not make dragging difficult to recognize.
- Static background geometry and shortened overlay labels are cached instead of rebuilt on every touch redraw.
- Outgoing Bluetooth HID requests best-effort low-latency L2CAP QoS (8 ms requested latency). This is not a guaranteed report interval; firmware and the laptop control the actual Bluetooth scheduling.

These changes reduce app-side overhead; end-to-end pointer latency must still be assessed on the laptop. If lag persists, compare with other Bluetooth peripherals disconnected and the phone close to the laptop, and check laptop Bluetooth-driver/power-saving settings.

- `minSdk` is **28**. Bluetooth HID Device APIs first appeared in Android 9. Some manufacturers disable the HID Device profile; the app reports service/registration failures. An emulator is not a substitute for a physical Bluetooth HID-capable phone.
- Windows and macOS support standard Bluetooth mice, but actual pairing and input interoperability must be tested on your phone and laptops. API level alone does not guarantee firmware support.
- If permission was denied permanently, use **App settings → Permissions → Nearby devices**.
- If registration fails, close any other Bluetooth keyboard/mouse-emulation app and tap **Retry mouse service**. Only one Android HID Device app can register at a time.
- If connection times out, try connecting from the laptop's Bluetooth settings, or remove/forget the phone on both sides and pair again while TouchPad is open and ready.
- The app lists all paired devices because Bluetooth device class information is not reliably sufficient to identify laptops. Choose your computer, not headphones or other peripherals.
- Android may disable its HID Host service while this app is registered, temporarily affecting keyboards/mice connected to the phone.

## Development and verification

Use the included Gradle wrapper and the Android SDK configured locally. Tasks: `:app:assembleDebug`, `:app:testDebugUnitTest`, and `:app:lintDebug`.

Unit tests cover report encoding, large-delta splitting, boot reports, taps, pointer motion, scrolling, double-tap drag, and cancellation. Hardware checks remain necessary:

- Pair and test pointer, click, double click, right click, wheel, and drag on Windows and macOS.
- Test Android 9 (legacy permissions) and Android 12+ (runtime permissions), denial/regrant, Bluetooth off/on, disconnect/reconnect, and leaving/reopening the app.
- Check that a held drag releases when interrupted, and that two-finger scrolling never produces an accidental click or pointer jump.

### Current verification

- Debug APK and instrumented-test APK compile successfully.
- All 28 local unit tests pass (including single-press window dragging, deferred-click cancellation, double-tap spacing/jitter, report-batching/order regressions, and the original template test).
- All 7 instrumented tests pass on the attached Samsung phone, including double-tap dragging with realistic tap spacing, fullscreen sizing, taps through status text, axis directions, Back navigation, and cancelling input on resize.
- Android lint completes with zero errors. Warnings include existing template resources/dependency versions, an obsolete lint checker bundled with the existing lifecycle dependency, and Android's advisory that large-screen devices may override requested landscape orientation.
- The latency improvements and double-tap drag fix have been installed on the phone and device-tested. Windows/macOS Bluetooth latency and actual host drag behavior still require testing with the laptop.

The Gradle daemon JVM criteria require Java 25. Select a **complete JDK** with `jlink` (for example Android Studio's bundled JBR), rather than VS Code's Java-extension runtime, which may lack that executable. If Gradle discovers the wrong runtime, constrain its Java installation discovery and Java home to the full JDK using the `org.gradle.java.installations.paths`, `org.gradle.java.installations.auto-detect=false`, and `org.gradle.java.home` system properties.