# Building the app yourself

Most people should download the ready-made APK from the [Releases page](https://github.com/chirag9849/open-ir-remote/releases). Build it yourself if you want to change the code or sign it with your own key.

The app is plain Java with no Gradle and no Android Studio project. It is built directly with the Android command-line tools: `javac`, `d8`, `aapt2`, `zipalign` and `apksigner`.

## How the code is laid out

All code is in `app/src/org/openirremote/`. There are no outside libraries.

| File | What it does |
|---|---|
| `Code.java` | Reads a code (protocol and numbers, raw timings, Pronto hex or a Flipper block) and turns it into the pattern of flashes and pauses that the IR blaster sends. Plain Java, so it is tested on any computer. |
| `FlipperFile.java` | Reads and writes Flipper Zero `.ir` code files. Also plain Java. |
| `Sender.java` | Sends timings through Android's IR service, with repeats. |
| `Device.java`, `Store.java` | One device and its buttons, and saving the device list on the phone. |
| `PowerNames.java` | Picks the On and Off buttons from a new device's button names. Plain Java, so it is tested too. |
| `MainActivity.java`, `DeviceActivity.java`, `LinkActivity.java` | The three screens: the home screen, one device's page, and voice control. `Ui.java` has small helpers that build them in code, with no layout files. |
| `LinkService.java`, `WsClient.java` | The voice link: a background service that keeps a secure WebSocket (a lasting two-way connection) open to Sinric Pro and checks each command's signature. |
| `FireActivity.java`, `BootReceiver.java` | Home-screen shortcuts, and restarting the voice link after the phone restarts. |
| `Files.java` | Opening and saving the `.ir` files you pick. |

`app/res/` holds the app icon. `tests/CodeTest.java` checks `Code`, `FlipperFile` and `PowerNames` against known codes and names.

## Run the tests (any computer with Java 11 or newer)

```bash
bash tools/run_tests.sh
```

The tests check the IR encoders against well-known real codes, such as the LG, Samsung and Sony TV power buttons, and check the code-file reader.

## Build on Linux or macOS

You need JDK 17 or newer and the Android SDK with `platforms;android-35` and `build-tools;35.0.1`.

```bash
export ANDROID_HOME=/path/to/android-sdk
bash tools/build_apk.sh
```

The APK appears in `build-out/`. Without signing settings, the script signs with a throwaway key. That is fine for trying the app, but an APK signed with a different key cannot update an installed release. To use your own keystore, set `KS_PATH`, `KS_PASS` and `KS_ALIAS` first.

## Build on Windows

1. Install JDK 17 or newer and the Android SDK command-line tools. Then, in **PowerShell**, from the command-line tools' `bin` folder, install the parts the build needs:

   ```powershell
   .\sdkmanager.bat --sdk_root="$env:LOCALAPPDATA\AndroidTools" "platforms;android-35" "build-tools;35.0.1" "platform-tools"
   ```

   If you already have an Android SDK, set `ANDROID_HOME` to it and install the same three parts there instead. The build script searches `ANDROID_HOME`, `JAVA_HOME` and `%LOCALAPPDATA%\AndroidTools` for the tools it needs, so the exact folder layout does not matter.
2. Copy `signing.example.ps1` to `signing.local.ps1` and fill in your keystore. That file is git-ignored.
3. Plug in the phone with USB debugging on. In PowerShell, from the repository folder, run:

   ```powershell
   powershell -ExecutionPolicy Bypass -File app\build.ps1
   ```

   Add `-NoInstall` at the end to only build. The `-ExecutionPolicy Bypass` part is needed because Windows blocks scripts by default.

## Builds on GitHub

`.github/workflows/build.yml` runs the tests and builds the APK on every push to `main`, every pull request and every manual run. The APK is attached to the run as an artifact, which you can download from the run's page in the Actions tab while signed in to GitHub. It comes as a zip file.

These test builds are always signed with a new throwaway key. Android will not install one over another, or over a release, because the keys differ. To switch, uninstall the app first, which deletes its saved devices. Export your devices as `.ir` files first if you want to keep them.

Pushing a tag such as `v0.1.0` builds the release. The build first runs `tools/check_release.sh`, which stops it unless the tag matches `android:versionName` in `app/AndroidManifest.xml` and `CHANGELOG.md` has a dated heading for that version, such as `## v0.1.0 - 2026-12-02`. It then signs the APK with the release key and creates a GitHub release. The release notes are the version's changelog section, plus the APK's SHA-256 checksum and its signing certificate (written by `tools/release_notes.sh`). A checksum file is attached next to the APK.

Release builds need two repository secrets, set under Settings, Secrets and variables, Actions:

- `SIGNING_KEYSTORE_B64`: the keystore file, base64-encoded
- `SIGNING_STORE_PASSWORD`: its password

The key alias is a repository variable, `SIGNING_KEY_ALIAS`, under the Variables tab of the same page. It defaults to `openir`. It is not a secret: it names the signature file inside every APK. GitHub hides the value of every secret in the public build logs, so an alias stored as a secret would hide every "openir" in them.

Only tag builds receive the release key. Without the secrets, tag builds stop with an error.
