# Setup: install the app and add a device

This guide takes about ten minutes. At the end, your phone will switch one device on and off.

## 1. Check your phone

You need an Android phone (Android 8 or newer) with an IR blaster. An IR blaster is a small dark window on the top edge of the phone. If you are not sure, search for your phone model plus "IR blaster". The app also shows a message on its main screen if it cannot find one.

## 2. Install the app

1. On the phone, open the project's [Releases page](https://github.com/chirag9849/open-ir-remote/releases) and download `OpenIRRemote.apk` from the newest release.
2. Open the downloaded file. Android will warn that the app is not from the Play Store and ask you to allow installs from this source. Allow it, then tap Install.
3. Google Play Protect may say it has not seen this app before, because the app is not in the Play Store. You can let it scan the app, then install it. The wording of this message differs between phones.

### Check the download (optional)

Every release is built from this repository's code on GitHub and signed with the same key. To check a downloaded APK on a computer with the Android build tools, run:

```bash
apksigner verify --print-certs OpenIRRemote.apk
```

The line `Signer #1 certificate SHA-256 digest` should read:

```
2f07a02ed5098be6b5aa874fd2f19ac43a2c143c533bf25bebd481b489700f2e
```

An APK signed with a different key is not an official release. Android also refuses to install it over the official app.

## 3. Add your first device

There are two ways. A code file is the easier one.

### From a code file

1. Find a `.ir` file for your device's brand and model. [Finding the IR codes](FINDING_CODES.md) explains where.
2. In the app, tap **Add a device from a .ir code file** and choose the file.
3. The app creates the device, adds every button it can read, and lists any it skipped.

### By typing a code

1. Tap **Add a device** and give it a name, such as "Bedroom TV".
2. Tap **Type a code**. Enter a button name, such as "Power", and the code. For example, `NEC 0x04 0x08` is the power button on many LG TVs.
3. Tap **Test** while pointing the phone at the device. If it works, tap **Save**.

## 4. Test the buttons

On the device's page, tap any button to send it. Point the top of the phone at the device, as you would a normal remote.

If nothing happens:

- Try the other files or codes for your brand. Brands often use different codes for different years.
- Raise **Send each press this many times** to 2 or 3. Some devices ignore a single short signal.
- Move closer. Phone IR blasters are weaker than most remotes; 3 to 5 metres is typical.

## 5. Choose the power button

On the device's page, pick the **Power button**. The app guesses one if a button is called "Power", "On" or similar.

- If the device has one power button that switches it both on and off, leave **Off button** as "same as On".
- If it has separate On and Off buttons, choose both. Separate buttons are better for voice control, because "turn off" then never turns the device on by mistake.

Tap **Save**. The main screen now shows a Power button, or On and Off buttons, next to the device.

## 6. Optional extras

- **Home-screen shortcut:** on the device's page, tap **Add a power shortcut to the home screen**.
- **Voice control:** see [Voice control with Google Home](GOOGLE_HOME.md).
- **Share your codes:** tap **Share these buttons as a .ir file** to save a file others can import.
