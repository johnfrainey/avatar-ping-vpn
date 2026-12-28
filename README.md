# AvatarPing

A native Android client for Xray-core based proxy and VPN servers. AvatarPing uses Android's VPN service to route device traffic through the selected server configuration.

[Download the latest APK](https://github.com/johnfrainey/avatar-ping-vpn/releases/latest) · [Report an issue](https://github.com/johnfrainey/avatar-ping-vpn/issues)

## Features

- Supports VLESS, VMess, Trojan, Shadowsocks, SOCKS and HTTP configurations
- Add servers and sync subscriptions
- View connection status, speed and traffic usage
- Automatic reconnection when enabled in settings
- Include or exclude individual apps from VPN routing
- English and Persian interface with connection logs

## Install and connect

1. Download and install `app-release.apk` from the [latest release](https://github.com/johnfrainey/avatar-ping-vpn/releases/latest). Android 7 or newer is required.
2. Open the app and add a valid configuration or subscription URL.
3. Select a server and tap Connect. Approve Android's VPN permission prompt.
4. If the connection drops, check the Logs screen. When reporting an issue, include your Android and app versions and relevant log messages with sensitive information removed.

A valid server or subscription is required. Connection stability also depends on the network and server.

## Build from source

The Android project is in [android](android/). Local builds require JDK 17, Gradle, Android SDK and NDK, and Go. Native build and verification scripts are in `android/scripts`.

```bash
cd android
bash scripts/build-xray-aar.sh
bash scripts/build-hevtun.sh
bash scripts/verify-native-libs.sh
gradle testDebugUnitTest
gradle assembleDebug
```

For automated builds, see [AvatarPing Android Build](.github/workflows/android-build.yml) under Actions. Publishing signed releases requires the repository's signing secrets to be configured.

## Project structure

- `android/app` and `android/ui` — application and Jetpack Compose interface
- `android/config` and `android/subscription` — configuration and subscription processing
- `android/vpn` and `android/xray` — VPN service and core integration
- `android/core`, `android/domain` and `android/data` — models, interfaces and storage
- `android/native` — native Xray bridge and build tools

## Technologies

Kotlin, Jetpack Compose, Android VpnService, [Xray-core](https://github.com/XTLS/Xray-core) and [hev-socks5-tunnel](https://github.com/heiher/hev-socks5-tunnel).
