#!/usr/bin/env bash
set -euo pipefail

# Builds real libhev-socks5-tunnel.so from official heiher/hev-socks5-tunnel via Android NDK.
# Provides zero-copy TUN -> SOCKS5 forwarding for AvatarPing's Android VpnService.
# Targets: arm64-v8a, armeabi-v7a, x86_64.

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
SRC_DIR="$ROOT_DIR/native/hevtun"
OUT_JNI_DIR="$ROOT_DIR/vpn/src/main/jniLibs"
HEVTUN_REPO="https://github.com/heiher/hev-socks5-tunnel.git"
HEVTUN_REF="${HEVTUN_REF:-2.7.5}"
APP_ABI="${APP_ABI:-arm64-v8a armeabi-v7a x86_64}"
APP_PLATFORM="${APP_PLATFORM:-android-24}"

if [ -z "${ANDROID_NDK_HOME:-}" ]; then
  echo "ERROR: ANDROID_NDK_HOME is not set." >&2
  exit 1
fi

if [ ! -d "$SRC_DIR/hev-socks5-tunnel" ]; then
  mkdir -p "$SRC_DIR"
  echo "Cloning official heiher/hev-socks5-tunnel ($HEVTUN_REF) with submodules..."
  git clone --recursive --depth 1 --branch "$HEVTUN_REF" "$HEVTUN_REPO" "$SRC_DIR/hev-socks5-tunnel"
fi

cat > "$SRC_DIR/Android.mk" <<'EOF'
include $(call all-subdir-makefiles)
EOF

cat > "$SRC_DIR/Application.mk" <<EOF
APP_ABI := $APP_ABI
APP_PLATFORM := $APP_PLATFORM
APP_OPTIM := release
APP_CFLAGS := -DPKGNAME=hev/htproxy -DCLSNAME=TProxyService
EOF

echo "Building libhev-socks5-tunnel.so for ABIs: $APP_ABI..."
"$ANDROID_NDK_HOME/ndk-build" \
  NDK_PROJECT_PATH="$SRC_DIR" \
  APP_BUILD_SCRIPT="$SRC_DIR/Android.mk" \
  NDK_APPLICATION_MK="$SRC_DIR/Application.mk" \
  NDK_LIBS_OUT="$OUT_JNI_DIR" \
  -j"$(nproc 2>/dev/null || echo 4)"

echo "Built libhev-socks5-tunnel.so libraries:"
find "$OUT_JNI_DIR" -name "*.so" -exec ls -lh {} \;
