# Changelog

## Unreleased

- A real app icon, in place of Android's generic "send" icon.
- Each screen's title bar names the screen or device. The home screen no longer shows the app name twice.
- The keyboard no longer opens by itself on a device page or the voice-control page.
- The README shows the app, explains each permission, and the setup guide explains how to check a download.

## v0.1.0 - 2026-12-02

- First public version.
- Add any number of devices, each with its own buttons.
- Import buttons from Flipper Zero `.ir` code files, or type codes in (protocol and numbers, raw timings or Pronto hex).
- Built-in protocols: NEC, NECext, Samsung32, SIRC, SIRC15, SIRC20, RC5, RC5X and RC6.
- Per-device repeat count and pause, for devices that miss a single signal.
- Voice control through Sinric Pro and Google Home, with separate or shared On and Off buttons.
- Home-screen power shortcuts, and sharing a device's buttons as a `.ir` file.
