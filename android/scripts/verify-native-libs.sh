#!/usr/bin/env bash
set -euo pipefail

# Verifies that genuine Xray-core AAR and hev-socks5-tunnel .so binaries exist for all
# required ABIs before Gradle builds an APK. Prevents accidental empty/stub builds.

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
AAR_PATH="$ROOT_DIR/xray/libs/libxraybridge.aar"
JNI_DIR="$ROOT_DIR/vpn/src/main/jniLibs"
REQUIRED_ABIS=("arm64-v8a" "armeabi-v7a" "x86_64")

if [ ! -f "$AAR_PATH" ]; then
  echo "ERROR: Missing $AAR_PATH. Run scripts/build-xray-aar.sh first." >&2
  exit 1
fi

AAR_SIZE=$(wc -c < "$AAR_PATH")
if [ "$AAR_SIZE" -lt 1048576 ]; then
  echo "ERROR: $AAR_PATH is unexpectedly small (${AAR_SIZE} bytes)." >&2
  exit 1
fi

echo "Checking ABIs inside libxraybridge.aar..."
for ABI in "${REQUIRED_ABIS[@]}"; do
  if ! unzip -l "$AAR_PATH" | grep -q "jni/${ABI}/libgojni.so"; then
    echo "ERROR: libxraybridge.aar missing jni/${ABI}/libgojni.so" >&2
    exit 1
  fi
  echo "  OK: libxraybridge.aar contains jni/${ABI}/libgojni.so"
done

echo "Checking hev-socks5-tunnel native libraries..."
for ABI in "${REQUIRED_ABIS[@]}"; do
  SO_FILE="$JNI_DIR/${ABI}/libhev-socks5-tunnel.so"
  if [ ! -f "$SO_FILE" ]; then
    echo "ERROR: Missing $SO_FILE. Run scripts/build-hevtun.sh first." >&2
    exit 1
  fi
  echo "  OK: $(ls -lh "$SO_FILE")"
done

echo "All native VPN engine binaries verified."
