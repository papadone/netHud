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

Review and accept the SDK license yourself. Package revisions available from SDK Manager may change; `build.sh` checks the API level and Build Tools revision. The SDK and JDK are not redistributed here.

## Signing and building

Keep two independent keys outside this repository. Use a separate store, alias and password file for each. Record the SHA-256 of each certificate (DER, 64 hex digits, no separators) from a trusted source when provisioning the keys. For example, use `sha256sum` on a previously verified DER certificate. Keep those pins independent of the current keystore selection. An installation can only be updated with its own signing identity.

Set `dev_cert` and `release_cert` to your recorded fingerprints. Each invocation below starts with a clean environment. Supply `NETHUD_KEY_PASS_FILE` inside the corresponding invocation only if the key password differs from the store password. Use a fresh output directory to keep older builds.

```sh
build_variant() {
  env -i HOME="$HOME" PATH="$jdk17_dir/bin:/usr/bin:/bin" LANG=C.UTF-8 \
    ANDROID_HOME="$sdk_dir" NETHUD_JDK="$jdk17_dir" NETHUD_OUT_DIR="$PWD/build" \
    NETHUD_DEV_CERT_SHA256="$dev_cert" NETHUD_RELEASE_CERT_SHA256="$release_cert" \
    NETHUD_KEYSTORE="$2" NETHUD_KEY_ALIAS="$3" NETHUD_KS_PASS_FILE="$4" \
    bash build.sh "$1"
}
build_variant Development /private/dev.p12 dev /private/dev-password
build_variant Release /private/release.p12 release /private/release-password
```

The build requires the selected variant's pin and checks the chosen alias before compilation, immediately before signing and on the signed APK. Both pins must differ when set. No signing identity is bundled.

| Configuration | Package | Label | Debuggable | Output in `build/` |
| --- | --- | --- | --- | --- |
| Development | com.nethud.app.dev | NetHUD DEV | yes | NetHUD-0.6.6-dev.apk |
| Release | com.nethud.app | NetHUD | no | NetHUD-0.6.6-release.apk |

Both use versionName `0.6.6` and versionCode `606` from the shared manifest. The new DEV installs independently of the old shared ID. Settings, permissions and updates stay separate. Test one active monitor at a time.

Development stages a separate manifest, app and notification labels, footer, overlay instructions and badge. Fully qualified component names and `aapt2 link --custom-package com.nethud.app` keep Java classes and R in the shared namespace. Release uses the original manifest and resources. The simulator lives in `variants/development/`. Balanced `// #if DEVELOPMENT` regions are selected before javac. Release excludes the simulator and periodic DEV performance logs.

The pipeline runs aapt2, javac, D8, deterministic ZIP packaging, zipalign and apksigner. The script atomically publishes each verified APK and its `.apk.sha256` file using relative symlinks. Dereference links with `cp -L` when copying. Output paths overlapping source or tooling are rejected.

## Resource-constrained hosts

Both shell entrypoints use `vps-heavy` when installed in PATH or `$HOME/.local/bin`; otherwise they run directly. On a shared VPS, check total available RAM, swap, CPU/load, disk and heavy processes first, keep at least 1 GiB available RAM, and run expensive steps sequentially through the shared wrapper. Swap is not RAM. Do not manually set `NETHUD_HEAVY_ACTIVE` to bypass the lock. The scripts do not impose CPU/RAM limits.

## APK checks

```sh
JAVA_HOME="$jdk17_dir" PATH="$jdk17_dir/bin:$PATH" ANDROID_HOME="$sdk_dir" \
  NETHUD_DEV_CERT_SHA256="$dev_cert" NETHUD_RELEASE_CERT_SHA256="$release_cert" \
  bash tools/run_heavy.sh python3 tools/verify_variants.py \
  build/NetHUD-0.6.6-dev.apk build/NetHUD-0.6.6-release.apk /path/to/verification-output
```

This inspects DEX tables, compiled resources, component names, V3 signatures and ZIP alignment. It requires distinct certificates and public keys and checks each supplied pin. The verifier expects metadata `0.6.6 / 606` and the Development/Release contents described above.

The shared AndroidManifest.xml defines versionName/versionCode. APK filenames include that versionName; the settings footer reads the installed package metadata instead of a hardcoded version. The Release APK can update a signed v0.6.5 Release installation (code 605).

The settings footer shows Release or Development in both languages. Quick Settings uses the monitoring state for the tile subtitle (On / Off, Вкл. / Откл.).
