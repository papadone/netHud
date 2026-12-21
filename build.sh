#!/usr/bin/env bash
# NetHUD: JDK17, Java11, Android API33; all generated files stay in a private work directory.
set -Eeuo pipefail
root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
if [[ ${NETHUD_HEAVY_ACTIVE:-0} != 1 ]]; then
  exec bash "$root/tools/run_heavy.sh" bash "$root/build.sh" "$@"
fi
fail() { printf 'build: ERROR: %s\n' "$*" >&2; exit 2; }
(( $# == 1 )) || fail 'usage: bash build.sh Development|Release (explicit configuration required)'
case "$1" in
  Development|development) variant=development; suffix=dev ;;
  Release|release) variant=release; suffix=release ;;
  *) fail 'expected Development or Release' ;;
esac
command -v python3 >/dev/null || fail 'Python 3 is required for deterministic packaging'
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}"
jdk="${NETHUD_JDK:-${JAVA_HOME:-}}"
if [[ -z "$jdk" ]]; then
  compiler="$(command -v javac || true)"
  [[ -n "$compiler" ]] || fail 'set NETHUD_JDK or JAVA_HOME to a JDK17 directory'
  jdk="$(dirname -- "$(dirname -- "$(readlink -f -- "$compiler")")")"
fi
[[ -x "$jdk/bin/java" && -x "$jdk/bin/javac" ]] || fail 'JDK java/javac not found'
version="$("$jdk/bin/javac" -version 2>&1)"
[[ "$version" == 'javac 17.'* ]] || fail "JDK17 required, found: $version"
export JAVA_HOME="$jdk"
export PATH="$jdk/bin:$PATH"
tools="$sdk/build-tools/33.0.2"
android_jar="$sdk/platforms/android-33/android.jar"
[[ -f "$android_jar" ]] || fail 'Android Platform API33 is missing (platforms/android-33/android.jar)'
[[ -f "$tools/source.properties" ]] || fail 'Android Build Tools33.0.2 are missing'
python3 - "$tools/source.properties" "$sdk/platforms/android-33/source.properties" <<'PY'
import sys
from pathlib import Path

def value(path, key):
    fields = dict(line.split('=', 1) for line in Path(path).read_text().splitlines() if '=' in line)
    return {k.strip(): v.strip() for k, v in fields.items()}.get(key)

if value(sys.argv[1], 'Pkg.Revision') != '33.0.2' or value(sys.argv[2], 'AndroidVersion.ApiLevel') != '33':
    sys.exit('build: ERROR: expected Build Tools33.0.2 and Platform API33')
PY
for name in aapt2 d8 zipalign apksigner; do
  [[ -x "$tools/$name" ]] || fail "missing executable Build Tools33.0.2: $name"
done
[[ -f "$tools/lib/d8.jar" && -f "$tools/lib/apksigner.jar" ]] || fail 'incomplete Build Tools installation'
[[ -r "${NETHUD_KEYSTORE:-}" ]] || fail 'set NETHUD_KEYSTORE explicitly; no application keystore is selected automatically'
[[ -r "${NETHUD_KS_PASS_FILE:-}" ]] || fail 'set NETHUD_KS_PASS_FILE to a readable password file'
key_pass="${NETHUD_KEY_PASS_FILE:-$NETHUD_KS_PASS_FILE}"
[[ -r "$key_pass" ]] || fail 'NETHUD_KEY_PASS_FILE is not readable'
[[ -n "${NETHUD_KEY_ALIAS:-}" ]] || fail 'set NETHUD_KEY_ALIAS explicitly'
[[ -f "$root/AndroidManifest.xml" && -d "$root/src" && -d "$root/res" ]] || fail 'application inputs are missing'
# Execute every external tool before creating any output or temporary build directory.
"$tools/aapt2" version
"$tools/d8" --version
"$tools/apksigner" version
alignment_status=0
"$tools/zipalign" -h >/dev/null 2>&1 || alignment_status=$?
case "$alignment_status" in
  0|1|2) ;;
  *) fail 'zipalign cannot execute' ;;
esac
# Pins come from the builder's trusted configuration, independent of the selected store.
case "$variant" in
  development) expected=${NETHUD_DEV_CERT_SHA256:-}; other=${NETHUD_RELEASE_CERT_SHA256:-} ;;
  release) expected=${NETHUD_RELEASE_CERT_SHA256:-}; other=${NETHUD_DEV_CERT_SHA256:-} ;;
esac
[[ $expected =~ ^[[:xdigit:]]{64}$ ]] || fail "missing or invalid $variant certificate SHA-256 pin"
[[ ${expected,,} != "${other,,}" ]] || fail 'Development and Release certificates must differ'
check_signer() {
  local actual
  actual=$("$jdk/bin/keytool" -exportcert -keystore "$NETHUD_KEYSTORE" \
    -storepass:file "$NETHUD_KS_PASS_FILE" -alias "$NETHUD_KEY_ALIAS" | sha256sum) ||
    fail 'cannot read signing certificate'
  [[ ${actual%% *} == "${expected,,}" ]] || fail "wrong signing certificate for $variant"
}
check_signer
# Manifest is the shared source of version metadata for both APK variants and UI.
version_name="$(python3 - "$root/AndroidManifest.xml" <<'PYVERSION'
import re, sys, xml.etree.ElementTree as ET
attrs = ET.parse(sys.argv[1]).getroot().attrib
name = attrs.get('{http://schemas.android.com/apk/res/android}versionName', '')
code = attrs.get('{http://schemas.android.com/apk/res/android}versionCode', '')
if not re.fullmatch(r'[0-9]+\.[0-9]+\.[0-9]+', name) or not code.isdigit() or int(code) < 1:
    sys.exit('build: ERROR: explicit semantic versionName and positive versionCode required in manifest')
print(name)
PYVERSION
)"
out="$(python3 - "$root" "${NETHUD_OUT_DIR:-$root/build}" "$sdk" "$jdk" <<'PY'
import sys
from pathlib import Path
root, out, sdk, jdk = (Path(arg).expanduser().resolve() for arg in sys.argv[1:])
protected = [root / p for p in ['src', 'res', 'variants', 'test', 'docs', 'tools', '.git', 'файлообменник']]
protected += [sdk, jdk]
if out == root or any(out == p or out.is_relative_to(p) or p.is_relative_to(out) for p in protected):
    sys.exit('build: ERROR: output directory overlaps source, tooling or protected project data')
print(out)
PY
)"
mkdir -p -- "$out"
work="$(mktemp -d "$out/.work.XXXXXXXX")"
cleanup() {
  local status=$?
  trap - EXIT
  rm -rf -- "$work"
  exit "$status"
}
trap cleanup EXIT
trap 'printf "build: ERROR at line %s (exit %s)\n" "$LINENO" "$?" >&2' ERR
mkdir -- "$work/generated" "$work/classes" "$work/dex"
printf 'JDK: %s; Java release11; min31 / compile33 / target33\n' "$version"
printf 'Configuration: %s\n' "$variant"
python3 "$root/tools/source_sets.py" "$root" "$variant" "$work/inputs"
echo '[1/8] aapt2 compile -> link'
"$tools/aapt2" compile --dir "$work/inputs/res" -o "$work/compiled.zip"
link_args=()
if [[ $variant == development ]]; then
  link_args=(--custom-package com.nethud.app)
fi
"$tools/aapt2" link "${link_args[@]}" -I "$android_jar" --manifest "$work/inputs/AndroidManifest.xml" \
  --min-sdk-version 31 --target-sdk-version 33 \
  --java "$work/generated" -o "$work/resources.apk" "$work/compiled.zip"
echo '[2/8] javac --release11'
python3 "$root/tools/package_build.py" sources "$work/sources.args" "$work/inputs/src" "$work/generated"
"$jdk/bin/javac" --release 11 -encoding UTF-8 -cp "$android_jar" -d "$work/classes" "@$work/sources.args"
echo '[3/8] D8'
python3 "$root/tools/package_build.py" classes "$work/classes" "$work/classes.jar"
"$tools/d8" --lib "$android_jar" --min-api 31 --output "$work/dex" "$work/classes.jar"
echo '[4/8] APK packaging'
python3 "$root/tools/package_build.py" apk "$work/resources.apk" "$work/dex" "$work/unsigned.apk"
echo '[5/8] zipalign'
"$tools/zipalign" -f 4 "$work/unsigned.apk" "$work/aligned.apk"
echo '[6/8] signing with explicitly selected key'
key_password_args=()
# apksigner caches file readers: reading the same one-line file twice reaches EOF.
# Without --key-pass it reuses the keystore password, as required for PKCS12.
if [[ ! "$key_pass" -ef "$NETHUD_KS_PASS_FILE" ]]; then
  key_password_args=(--key-pass "file:$key_pass")
fi
check_signer
"$tools/apksigner" sign --min-sdk-version 31 --v1-signing-enabled false --v2-signing-enabled false --v3-signing-enabled true --v4-signing-enabled false --ks "$NETHUD_KEYSTORE" --ks-key-alias "$NETHUD_KEY_ALIAS" \
  --ks-pass "file:$NETHUD_KS_PASS_FILE" "${key_password_args[@]}" --out "$work/NetHUD.apk" "$work/aligned.apk"
echo '[7/8] verify signed APK'
"$tools/zipalign" -c -v 4 "$work/NetHUD.apk"
"$tools/apksigner" verify --verbose --print-certs "$work/NetHUD.apk" | tee "$work/signature.txt"
grep -Fxq 'Number of signers: 1' "$work/signature.txt" || fail 'expected one signer'
grep -Fxq "Signer #1 certificate SHA-256 digest: ${expected,,}" "$work/signature.txt" ||
  fail 'unexpected APK signer'
echo '[8/8] prepare checksum and publish verified pair'
python3 "$root/tools/publish_build.py" "$work/NetHUD.apk" "$out" "$suffix" "$version_name"
