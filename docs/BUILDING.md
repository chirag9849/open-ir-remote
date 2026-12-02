# Building the app yourself

Most people should download the ready-made APK from the [Releases page](https://github.com/chirag9849/open-ir-remote/releases). Build it yourself if you want to change the code or sign it with your own key.

The app is plain Java with no Gradle and no Android Studio project. It is built directly with the Android command-line tools: `javac`, `d8`, `aapt2`, `zipalign` and `apksigner`.

## Run the tests (any computer with Java 11 or newer)

```bash
bash tools/run_tests.sh
```

The tests check the IR encoders against well-known real codes, such as the LG, Samsung and Sony TV power buttons, and check the code-file reader.

## Build on Linux or macOS

You need a JDK 17 and the Android SDK with `platforms;android-35` and `build-tools;35.0.1`.

```bash
export ANDROID_HOME=/path/to/android-sdk
bash tools/build_apk.sh
```

The APK appears in `build-out/`. Without signing settings, the script signs with a throwaway key. That is fine for trying the app, but an APK signed with a different key cannot update an installed release. To use your own keystore, set `KS_PATH`, `KS_PASS` and `KS_ALIAS` first.

## Build on Windows

1. Install a JDK 17 and the Android SDK command-line tools. Then, in **PowerShell**, from the command-line tools' `bin` folder, install the parts the build needs:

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

These test builds are signed with a new throwaway key each time, unless the repository's signing secrets are set. Android will not install one over another, or over a release, because the keys differ. To switch, uninstall the app first, which deletes its saved devices. Export your devices as `.ir` files first if you want to keep them.

Pushing a tag such as `v0.1.0` also creates a GitHub release with the signed APK. Release builds need three repository secrets, set under Settings, Secrets and variables, Actions:

- `SIGNING_KEYSTORE_B64`: the keystore file, base64-encoded
- `SIGNING_STORE_PASSWORD`: its password
- `SIGNING_KEY_ALIAS`: the key alias

Without them, pushes still build with a throwaway key, but tag builds stop with an error.
