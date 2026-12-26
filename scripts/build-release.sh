#!/usr/bin/env bash
# Build the signed release APK of ClassicDroid. Run on a Debian 13 machine with the
# Android SDK (platform 36, build-tools 36.x) and JDK 17.
# On jarvis, run this on the laptop (SSH alias laptop); do not build on jarvis itself.
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/.." && pwd)
cd "$ROOT"

# --- Java 17 ---
if [ -z "${JAVA_HOME:-}" ] || [ ! -x "$JAVA_HOME/bin/javac" ]; then
  if [ -x "$HOME/.local/opt/jdk17/bin/javac" ]; then export JAVA_HOME="$HOME/.local/opt/jdk17"; fi
fi
if [ -z "${JAVA_HOME:-}" ] && command -v java >/dev/null 2>&1; then JAVA_HOME=$(dirname "$(dirname "$(readlink -f "$(command -v java)")")"); export JAVA_HOME; fi
[ -x "${JAVA_HOME:-}/bin/javac" ] || { echo "JDK 17 not found. Set JAVA_HOME."; exit 1; }
export PATH="$JAVA_HOME/bin:$PATH"

# --- Android SDK ---
export ANDROID_HOME="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}"
[ -d "$ANDROID_HOME/platforms" ] || { echo "Android SDK not found at $ANDROID_HOME. Set ANDROID_HOME."; exit 1; }
if [ ! -f local.properties ]; then echo "sdk.dir=$ANDROID_HOME" > local.properties; fi
BT=$(ls -1 "$ANDROID_HOME/build-tools" 2>/dev/null | sort -V | tail -n 1)

# --- Release keystore (created once, kept outside the repo) ---
KEYDIR="${CLASSICDROID_KEYDIR:-$HOME/classicdroid-keys}"
KS="${CLASSICDROID_KS:-$KEYDIR/release.keystore}"
PROPS="$KEYDIR/keystore.properties"
mkdir -p "$KEYDIR"
if [ ! -f "$KS" ]; then
  echo "Creating a new release keystore at $KS (back it up: updates need the same key)."
  PASS=$(openssl rand -hex 16 2>/dev/null || head -c 24 /dev/urandom | base64 | tr -dc 'A-Za-z0-9' | head -c 24)
  "$JAVA_HOME/bin/keytool" -genkeypair -keystore "$KS" -storepass "$PASS" -keypass "$PASS" \
    -alias classicdroid -dname "CN=ClassicDroid,O=ClassicDroid,C=US" -keyalg RSA -keysize 4096 -validity 10000
  umask 077
  printf 'CLASSICDROID_KS_PASS=%s\nCLASSICDROID_KEY_ALIAS=classicdroid\nCLASSICDROID_KEY_PASS=%s\n' "$PASS" "$PASS" > "$PROPS"
  chmod 600 "$PROPS" "$KS"
fi
if [ -f "$PROPS" ]; then set -a; . "$PROPS"; set +a; fi
export CLASSICDROID_KS="$KS"

# --- Build ---
LOG="${CLASSICDROID_LOG:-$ROOT/build-release.log}"
echo "Building ClassicDroid release (log: $LOG) ..."
./gradlew --no-daemon assembleRelease > "$LOG" 2>&1 || { echo "Build failed. Last lines:"; tail -n 40 "$LOG"; exit 1; }

APK="$ROOT/app/build/outputs/apk/release/app-release.apk"
[ -f "$APK" ] || { echo "APK not found at $APK"; exit 1; }
mkdir -p "$ROOT/dist"
OUT="$ROOT/dist/classicdroid-release.apk"
cp "$APK" "$OUT"
echo "APK: $OUT ($(stat -c%s "$OUT") bytes)"
"$ANDROID_HOME/build-tools/$BT/apksigner" verify --verbose --print-certs "$OUT" | grep -E "Verifies|Verified using|Signer #1 certificate DN" || true
sha256sum "$OUT"
