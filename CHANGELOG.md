# Changelog

## v0.1.1 - 2026-12-02

- A real app icon, in place of Android's generic "send" icon.
- Each screen's title bar names the screen or device. The home screen no longer shows the app name twice.
- The keyboard no longer opens by itself on a device page or the voice-control page.
- The README shows the app, explains each permission, and the setup guide explains how to check a download.
- Typing only commas in "Type a code" no longer closes the app. Codes pasted from web pages, with no-break spaces or "NEC: 0x04 0x08", now read.
- Raw codes need at least a mark, a space and a mark, so every accepted code can be sent. Very large raw numbers are refused instead of wrapping round.
- A code file that starts with a byte-order mark keeps its first button.
- The power-button guess never uses an Off button for On, and it knows names such as "On_off", "On/Off" and "Standby".
- Saving Sinric Pro keys or a device ID connects the voice link at once, instead of after a wait of up to a minute.
- The app warns when two devices share one Sinric Pro device ID.
- Deleting a device greys out its home-screen shortcut and updates the voice link. Renaming a device updates its title bar and its shortcut label.
- The voice link refuses oversized or malformed messages and compares signatures in constant time.
- Deleting a device, or saving the keys again, while the voice link is connected no longer closes the app.
- Shared file names keep letters from any language. Importing a file with no name no longer closes the app.
- Release builds check that the tag, the app version and the changelog agree. Only tag builds get the release key, and the release notes list the APK's SHA-256 and its signing certificate.
- Every pull request and release is tested on Android emulators for Android 8.0, 11 and 15 (see docs/BUILDING.md).
- `tools/build_apk.sh` works from a folder with spaces in its path, and says plainly what is missing when the SDK or JDK is not found.

## v0.1.0 - 2026-12-02

- First public version.
- Add any number of devices, each with its own buttons.
- Import buttons from Flipper Zero `.ir` code files, or type codes in (protocol and numbers, raw timings or Pronto hex).
- Built-in protocols: NEC, NECext, Samsung32, SIRC, SIRC15, SIRC20, RC5, RC5X and RC6.
- Per-device repeat count and pause, for devices that miss a single signal.
- Voice control through Sinric Pro and Google Home, with separate or shared On and Off buttons.
- Home-screen power shortcuts, and sharing a device's buttons as a `.ir` file.
