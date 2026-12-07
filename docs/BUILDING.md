# Building NetHUD

## Toolchain

Use Linux x86_64, Bash, Python **3.9+**, JDK **17**, Android Platform **API 33 revision 3 (extension 3)** and Android Build Tools **33.0.2**. Java compilation uses `--release 11`; APK minSdk is 31 and targetSdk is 33. No Gradle, NDK, emulator, Android Studio or third-party Java dependencies are required. The source uses Android/Java platform APIs.

Install JDK 17 and obtain [Android command-line tools](https://developer.android.com/studio#command-tools) separately under their own licenses. For the accepted toolchain, command-line tools 12.0 were used. With your chosen paths:

```sh
jdk17_dir=/path/to/jdk-17
sdk_dir=/path/to/android-sdk
JAVA_HOME="$jdk17_dir" PATH="$jdk17_dir/bin:$PATH" \
  "$sdk_dir/cmdline-tools/12.0/bin/sdkmanager" --sdk_root="$sdk_dir" \
  "platforms;android-33" "build-tools;33.0.2"
```

Review and accept the SDK license yourself. Package revisions available from SDK Manager may change; `build.sh` checks the pinned platform/build-tools revisions. The SDK and JDK are not redistributed here.

## Signing

Select your own keystore and alias. Keep keystores and password files **outside this repository**. If creating a new key, use your installed JDK's `keytool` interactively; the repository contains no preset release identity or signing password. A new certificate cannot update an installation signed with another certificate.

The build requires `NETHUD_KEYSTORE`, `NETHUD_KEY_ALIAS` and `NETHUD_KS_PASS_FILE`. Passwords are read from files, not plaintext command-line values. If key/store passwords differ, provide `NETHUD_KEY_PASS_FILE` separately; otherwise omit it.

## Both configurations

```sh
export ANDROID_HOME="$sdk_dir"
export NETHUD_JDK="$jdk17_dir"
export NETHUD_KEYSTORE=/path/outside/repository/nethud-signing.p12
export NETHUD_KEY_ALIAS=your-key-alias
export NETHUD_KS_PASS_FILE=/path/outside/repository/store-password-file
export NETHUD_OUT_DIR="$PWD/build"

bash build.sh Development
bash build.sh Release
```

An explicit configuration is required. Outputs are `build/NetHUD-0.6.4-dev.apk`, `build/NetHUD-0.6.4-release.apk` and their `.apk.sha256` files. Development is debuggable; Release is not. Both have package `com.nethud.app`, versionName `0.6.4`, versionCode `604`.

Pipeline: source selection → aapt2 compile/link → javac → D8 → deterministic ZIP packaging → zipalign → apksigner → alignment/signature verification. Only shared `src/`, `res/` and `AndroidManifest.xml` enter Release. Three simulator classes and their resources live in `variants/development/`. Balanced `// #if DEVELOPMENT` regions in common integration classes are selected before compilation; there is no runtime flag or simulator stub in Release.

The script preflights inputs before creating its private build directory and atomically publishes each verified APK/checksum pair using relative symlinks. When copying APKs elsewhere, dereference links (`cp -L`). Output paths overlapping source/tooling are rejected. The selected signing key is never inferred automatically.

## Resource-constrained hosts

Both shell entrypoints use `vps-heavy` when installed in PATH or `$HOME/.local/bin`; otherwise they run directly. On a shared VPS, check total available RAM, swap, CPU/load, disk and heavy processes first, keep at least 1 GiB available RAM, and run expensive steps sequentially through the shared wrapper. Swap is not RAM. Do not manually set `NETHUD_HEAVY_ACTIVE` to bypass the lock. The scripts do not impose CPU/RAM limits.

## APK checks

```sh
JAVA_HOME="$jdk17_dir" PATH="$jdk17_dir/bin:$PATH" ANDROID_HOME="$sdk_dir" \
  bash tools/run_heavy.sh python3 tools/verify_variants.py \
  build/NetHUD-0.6.4-dev.apk build/NetHUD-0.6.4-release.apk /path/to/verification-output
```

This inspects DEX tables, compiled resources and manifest, V3 signing and zip alignment. The verifier expects metadata `0.6.4 / 604` and the Development/Release contents described above.

The shared AndroidManifest.xml defines versionName/versionCode. APK filenames include that versionName; the settings footer reads the installed package metadata instead of a hardcoded version. Code 604 exceeds all inspected prior APK codes (1). GitHub tag v0.6.4 and Release publication are reserved for owner acceptance.
