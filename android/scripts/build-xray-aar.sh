#!/usr/bin/env bash
set -euo pipefail

# Builds real libxraybridge.aar from official XTLS/Xray-core using gomobile bind.
# Targets: arm64-v8a, armeabi-v7a, x86_64 (Android API 24+).
#
# Requirements:
#   - Go 1.23+
#   - ANDROID_HOME / ANDROID_SDK_ROOT
#   - ANDROID_NDK_HOME (r26b/r27 recommended)
#   - gomobile (installed automatically if missing)

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
BRIDGE_DIR="$ROOT_DIR/native/xray-bridge"
OUT_DIR="$ROOT_DIR/xray/libs"
OUT_AAR="$OUT_DIR/libxraybridge.aar"
OUT_JAR="$OUT_DIR/libxraybridge.jar"
ANDROID_API="${ANDROID_API:-24}"
TARGETS="${TARGETS:-android/arm64,android/arm,android/amd64}"
GOMOBILE_VERSION="v0.0.0-20250606033058-a2a15c67f36f"

mkdir -p "$OUT_DIR"

if ! command -v go >/dev/null 2>&1; then
  echo "ERROR: Go compiler not found in PATH." >&2
  exit 1
fi

if [ -z "${ANDROID_NDK_HOME:-}" ]; then
  echo "ERROR: ANDROID_NDK_HOME is not set." >&2
  exit 1
fi

if ! command -v gomobile >/dev/null 2>&1; then
  echo "Installing gomobile and gobind..."
  go install "golang.org/x/mobile/cmd/gomobile@$GOMOBILE_VERSION"
  go install "golang.org/x/mobile/cmd/gobind@$GOMOBILE_VERSION"
fi

export PATH="$(go env GOPATH)/bin:$PATH"

echo "Initializing gomobile..."
gomobile init

cd "$BRIDGE_DIR"
if [ -n "${XRAY_CORE_REF:-}" ]; then
  echo "Pinning github.com/xtls/xray-core to ${XRAY_CORE_REF}..."
  go get "github.com/xtls/xray-core@${XRAY_CORE_REF}"
fi
echo "Resolving Go modules (official XTLS/Xray-core)..."
go mod download
go mod download golang.org/x/mobile
go vet ./...
go test -v ./...

echo "Compiling libxraybridge.aar for targets: $TARGETS (androidapi=$ANDROID_API)..."
gomobile bind \
  -v \
  -target="$TARGETS" \
  -androidapi="$ANDROID_API" \
  -ldflags="-s -w -buildid=" \
  -trimpath \
  -o "$OUT_AAR" \
  .

echo "Successfully built: $OUT_AAR"
ls -lh "$OUT_AAR"
unzip -p "$OUT_AAR" classes.jar > "$OUT_JAR"
test -s "$OUT_JAR"
echo "Extracted bridge classes: $OUT_JAR"
