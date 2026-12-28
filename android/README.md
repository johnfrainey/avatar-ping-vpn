# AvatarPing — Native Android Xray-core VPN Client

**Package ID:** `com.avatarping.vpn`  
**Tagline:** Fast. Secure. Connected. (`سریع. امن. متصل.`)  
**Default Language:** Persian (Farsi, RTL) · Secondary: English (LTR)

AvatarPing is a native Android VPN client written in **Kotlin** and **Jetpack Compose (Material 3)** using **Clean Architecture + MVVM**, powered by the official **XTLS/Xray-core** engine (compiled via `gomobile bind` into `libxraybridge.aar`) and **heiher/hev-socks5-tunnel** (`libhev-socks5-tunnel.so`) over Android `VpnService`.

## Architecture

```text
Android Apps ──► VpnService TUN (tun0, 198.18.0.1/30)
                        │
                        ▼
           hev-socks5-tunnel (C / NDK)
                        │  127.0.0.1:10808 (SOCKS5 + UDP)
                        ▼
       Xray-core (Go / gomobile libxraybridge.aar)
                        │  VpnService.protect(fd) bound via RegisterDialerController
                        ▼
                 Physical Network
```

### Modules
| Module | Responsibility |
| :--- | :--- |
| `:app` | Entry point, Hilt DI, Navigation, Manifest, Launcher Icons, Persian/English resources |
| `:core` | Pure Kotlin domain models, traffic formatters, `LogRedactor` |
| `:domain` | Repository interfaces |
| `:config` | VLESS / VMess / Trojan / Shadowsocks / SOCKS / HTTP / Xray JSON parser, validator & `XrayJsonBuilder` |
| `:subscription` | Base64 / plain / JSON subscription parser + `Subscription-Userinfo` header reader |
| `:data` | Room DB, DataStore preferences, `AndroidKeystoreCipher` (AES-256-GCM), OkHttp subscription sync |
| `:xray` | `XrayEngine` contract + `XrayBridgeAdapter` calling real `xraybridge.Xraybridge` |
| `:vpn` | `AvatarPingVpnService`, `TProxyService` JNI, `VpnStateMachine`, `NetworkChangeMonitor`, `BootReceiver` |
| `:ui` | Material 3 theme & all 10 Jetpack Compose screens |

## Native Binaries (Never Simulated)

This repository **never** commits fake `.aar` or `.so` stubs. Both native engines are built reproducibly from official upstream source code:

1. **Xray-core Bridge (`native/xray-bridge/` → `xray/libs/libxraybridge.aar`)**
   ```bash
   ./scripts/build-xray-aar.sh
   ```
   Requires Go 1.23+, Android NDK r27+, and `gomobile`. Targets `arm64-v8a`, `armeabi-v7a`, and `x86_64` (Android API 24+).

2. **hev-socks5-tunnel (`native/hevtun/` → `vpn/src/main/jniLibs/<abi>/libhev-socks5-tunnel.so`)**
   ```bash
   ./scripts/build-hevtun.sh
   ```
   Clones official `heiher/hev-socks5-tunnel` recursively and compiles via `ndk-build`.

3. **Verification Gate**
   ```bash
   ./scripts/verify-native-libs.sh
   ```
   Fails immediately if any ABI binary is missing before Gradle builds an APK.

## GitHub Actions APK Pipeline

Push the contents of this `android/` directory to the root of your GitHub repository. The included workflow `.github/workflows/android-build.yml` runs on `push` to `main` and manual `workflow_dispatch`:

1. Installs JDK 17, Go 1.23.4, Android SDK 35, and NDK 27.2.12479018.
2. Compiles `libxraybridge.aar` from official `XTLS/Xray-core` (cached).
3. Compiles `libhev-socks5-tunnel.so` for `arm64-v8a`, `armeabi-v7a`, and `x86_64` (cached).
4. Runs `verify-native-libs.sh`.
5. Runs `gradle testDebugUnitTest` across all modules.
6. Builds and uploads `AvatarPing-debug-apk`.
7. Builds and uploads signed `AvatarPing-release-apk` when these GitHub Secrets are configured:
   - `ANDROID_KEYSTORE_BASE64`
   - `ANDROID_KEYSTORE_PASSWORD`
   - `ANDROID_KEY_ALIAS`
   - `ANDROID_KEY_PASSWORD`

## Security & Honest Connectivity Guarantees

- **No fake "Connected" state:** `AvatarPingVpnService` runs a real HTTPS probe through the active Xray-core outbound (`measureActiveDelay`) **after** TUN and `hev-socks5-tunnel` start, and transitions to `CONNECTED` only if the probe succeeds.
- **Connection recovery:** When Auto-reconnect is enabled, the service checks the tunnel every 30 seconds and restarts it after two consecutive failed probes; it also checks reachability after an underlying network change.
- **Subscription details:** The subscriptions screen displays remaining quota and days until expiry when the provider supplies `Subscription-Userinfo` metadata.
- **In-app updates:** The app checks the latest GitHub release and links to its release APK when a newer version is published.
- **No traffic loops:** Every outbound socket from Xray-core calls `VpnService.protect(fd)` via `internet.RegisterDialerController` and `RegisterListenerController`, plus `addDisallowedApplication(packageName)`.
- **No secrets in logs:** `LogRedactor` strips UUIDs, passwords, REALITY keys, shortIds, bearer tokens, and query secrets before writing logs.
- **Encrypted at rest:** Room stores serialized server configs and subscription URLs encrypted with AES-256-GCM via `AndroidKeystoreCipher`. Cloud backup is disabled (`allowBackup="false"`).
- **Kill-Switch limitation:** Android enforces leak-proof kill-switch exclusively at the OS level under *Settings → Network & internet → VPN → AvatarPing → Always-on VPN & Block connections without VPN*.

## License & Third-Party Notices

Licensed under Apache-2.0. See `LICENSE` and `THIRD_PARTY_NOTICES.md` for MPL-2.0 (Xray-core), MIT (`hev-socks5-tunnel`), and AndroidX notices.
