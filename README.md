# Open IR Remote

Open IR Remote turns an Android phone with an infrared (IR) blaster into a remote control for almost any device: a TV, projector, speaker, air conditioner or fan. You add your own devices and their buttons. You can then press them in the app, from a home-screen shortcut, or by voice through Google Home ("Hey Google, turn on the projector").

An IR blaster is a small infrared light on the top edge of some phones. It sends the same invisible signals as a normal remote. Many Xiaomi, Redmi and Poco phones have one, as do some OnePlus, Honor, Huawei and Vivo models. The app needs Android 8 or newer, and it tells you if your phone has no IR blaster.

## What it does

- **Any device.** Add as many devices as you like, each with its own buttons.
- **Ready-made codes.** Import a device's buttons from a free code file. The app reads the Flipper Zero `.ir` format, used by large community libraries with thousands of TVs, projectors and air conditioners. You can also type a code in.
- **Common protocols built in.** NEC, NECext, Samsung32, Sony SIRC, SIRC15 and SIRC20, Philips RC5, RC5X and RC6, plus raw timings and Pronto hex. When typing a code, use these exact names.
- **Voice control.** Link the app to Google Home through Sinric Pro, a smart-home service that is free for 3 devices. Google Home routines can then switch several devices with one phrase. While voice control is on, the app keeps running in the background and shows a small notification.
- **Home-screen shortcuts.** One tap turns a device on.
- **Share what works.** Save a device's buttons as a `.ir` file and give it to someone with the same device.

All settings stay on the phone. The only outside connection is the optional link to Sinric Pro, and only when you switch it on.

## Get started

1. Download `OpenIRRemote.apk` from the [Releases page](https://github.com/chirag9849/open-ir-remote/releases) and install it. Android will ask you to allow installs from your browser or file app. If the Releases page is empty, no release is out yet; [Building the app yourself](docs/BUILDING.md) explains the other options.
2. Follow the [setup guide](docs/SETUP.md) to add your first device and find its codes.
3. Optional: follow the [Google Home guide](docs/GOOGLE_HOME.md) to control it by voice.

## Guides

- [Setup: install the app and add a device](docs/SETUP.md)
- [Finding the IR codes for your device](docs/FINDING_CODES.md)
- [Voice control with Google Home](docs/GOOGLE_HOME.md)
- [Building the app yourself](docs/BUILDING.md)

## Limits

- The phone can send IR but cannot read it. So it cannot copy buttons from your old remote; codes come from code files or are typed in.
- IR needs a clear line of sight from the phone to the device, like a normal remote.
- Voice control needs the phone switched on, near the device and connected to the internet.

## Contributing

Bug reports, code files that work for your devices, and fixes are welcome. Open an issue or a pull request. The IR code tests run on any computer with Java: `bash tools/run_tests.sh`.

## License

MIT. See [LICENSE](LICENSE).
