# Building the app yourself

Most people should download the ready-made APK from the Releases page. Build it yourself if you want to change the code or sign it with your own key.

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

1. Unpack the Android command-line tools under `%LOCALAPPDATA%\AndroidTools`: a JDK, `d8.jar`, `aapt2.exe`, `zipalign.exe`, `apksigner.jar`, `platform-tools` and `platform\android-35\android.jar`.
2. Copy `signing.example.ps1` to `signing.local.ps1` and fill in your keystore. That file is git-ignored.
3. Plug in the phone with USB debugging on and run `app\build.ps1`. Add `-NoInstall` to only build.

## Builds on GitHub

`.github/workflows/build.yml` runs the tests and builds the APK on every push and pull request. The APK is attached to the run as an artifact.

Pushing a tag such as `v0.1.0` also creates a GitHub release with the signed APK. Release builds need three repository secrets, set under Settings, Secrets and variables, Actions:

- `SIGNING_KEYSTORE_B64`: the keystore file, base64-encoded
- `SIGNING_STORE_PASSWORD`: its password
- `SIGNING_KEY_ALIAS`: the key alias

Without them, pushes still build with a throwaway key, but tag builds stop with an error.
