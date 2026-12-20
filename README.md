# Phone Diagnostic Tool

Privacy-focused Android diagnostics: CPU, GPU, battery, RAM, storage, display, sensors, cameras, and optional network latency — all on-device. Includes a hands-on phone checkup and **signed checkup certificates** for buying and selling used phones.

**No accounts. No analytics SDKs. No cloud upload of reports.**

[![Latest release](https://img.shields.io/github/v/release/ScoobyDouche/PhoneDiagnosticTool)](https://github.com/ScoobyDouche/PhoneDiagnosticTool/releases/latest)
[![Build APK](https://github.com/ScoobyDouche/PhoneDiagnosticTool/actions/workflows/build-apk.yml/badge.svg)](https://github.com/ScoobyDouche/PhoneDiagnosticTool/actions/workflows/build-apk.yml)

## Screenshots

| Overview | CPU / SoC | Battery | Sensors | More |
|:--:|:--:|:--:|:--:|:--:|
| <img src="docs/screenshots/01-overview.jpg" alt="Overview screen with the overall health score, quick buttons for checkup, speed tests and privacy, and device details" width="170" /> | <img src="docs/screenshots/02-cpu.jpg" alt="CPU screen showing chip, core types, topology, frequency range and instruction-set features" width="170" /> | <img src="docs/screenshots/03-battery.jpg" alt="Battery screen showing charge level, charging state, time to full, temperature and voltage" width="170" /> | <img src="docs/screenshots/04-sensors.jpg" alt="Sensors screen listing fitted standard sensors and camera details" width="170" /> | <img src="docs/screenshots/05-more.jpg" alt="More screen listing diagnostics and the Phone checkup and Checkup certificate entries" width="170" /> |

| Phone checkup | Checkup certificate | Certificate PDF |
|:--:|:--:|:--:|
| <img src="docs/screenshots/06-checkup.jpg" alt="Phone checkup with 18 hands-on tests and a passed / failed summary" width="170" /> | <img src="docs/screenshots/07-certificate.jpg" alt="Certificate ready, with a verification code and every check passed, including made by an official release of this app" width="170" /> | <img src="docs/screenshots/08-certificate-pdf.jpg" alt="One-page PDF certificate with health score, condition, checkup results and verification code" width="240" /> |

Captured on a Galaxy Z Flip4 running Android 16, release 1.7.0.

## Features

**Selling or buying a used phone**
- **Phone checkup** — guided hardware tests for buying or selling a used phone: touch grid, multi-touch, display colours / dead pixels, loudspeaker, earpiece, vibration, flashlight, volume buttons, proximity, light and motion sensors, charging port, headphones, back and front camera (via the system camera app, no camera permission), Wi-Fi, Bluetooth and a 10-minute screen-on battery drain test; results go into reports
- **Checkup certificate** — a one-page PDF for the buyer plus a signed file; the phone's secure hardware signs it and Android's key attestation proves it came from the official app on a phone running its maker's software, unedited. Check any certificate offline under More → Checkup certificate
- **Shop mode** (off by default) — your shop name, contact line and logo on certificates, a stock label per phone, and a CSV list of every phone you certify; certificates made on customers' phones can be checked and added to the list on the shop's own phone, and re-issued under the shop's branding

**Device and hardware**
- **Overview** — model, Android version, security patch, fingerprint, board, bootloader, kernel, uptime
- **CPU / SoC** — chip, core designs (Cortex-A / X, Kryo), cluster layout and peak clocks, governors, available frequencies, instruction-set features, live per-core clocks
- **GPU** — OpenGL ES renderer and version
- **Battery** — real full capacity measured over a charge (no special access), charge, health, temperature, voltage, charging power, charger rating, time to full, drain rate and time left, remaining energy, capacity wear and cycle count (where available)
- **RAM** — usage, kernel stats (cached, buffers, swap, ZRAM) and process detail (system-wide with Shizuku/root)
- **Storage** — volumes, per-app breakdown (requires Usage Access), flash type and wear (UFS / eMMC)
- **Display** — resolution modes, refresh rates, HDR formats and peak brightness, wide colour gamut
- **Sensors** — every sensor named with its unit (including hinge angle, heading and vendor sensors), which standard sensors are fitted or missing, reporting mode / wake-up / batching, live streaming with per-axis charts and measured rate
- **Hardware and platform** — every screen (cover screens included), biometric readers, NFC / UWB / eSIM / infrared, Wi-Fi bands, positioning chip, SIM slots, Vulkan and OpenGL ES versions, audio latency class, vibration motor, memory page size, Treble / seamless updates
- **Cameras** — facing, pixel array, focal lengths, hardware level, ISO / exposure ranges, flash, capabilities (no camera permission)
- **Media codecs** — every video and audio format, hardware vs software playback and recording, max resolution and frame rate
- **Thermals** — every zone with readable names, Android's thermal status and throttling headroom
- **System activity** — awake vs deep-sleep time since boot, last wake reason, top wakeup sources
- **Network** — IPs, DNS / private DNS, Wi-Fi standard (4 to 7, 6E) / band / signal, cellular generation (2G to 5G) and signal, latency probe with burst stats, internet speed test (download / upload, data-capped, smaller cap on metered connections), IPv6 / captive-portal / Private DNS checks
- **Security** — verified boot, bootloader lock, encryption, SELinux, patch age, StrongBox / hardware keystore
- **Connectivity** — NFC / Bluetooth state, connected audio devices

**Privacy**
- **Privacy audit** — which apps hold camera, microphone, location, contacts, SMS and other sensitive permissions, and which have accessibility, keyboard, notification or device-admin access; apps that were not installed from a store, have no launcher icon or run unrestricted in the background are marked; a summary card says how many things are worth a look
- **Device checks** — screen lock, encryption, bootloader, patch age, USB / wireless debugging, VPN, Private DNS, location services, user-installed CA certificates (can intercept "secure" traffic), organisation management / work profile, open Wi-Fi
- **With Shizuku or root** — which apps can draw over other apps, install apps or read usage, and which used the camera, microphone or location in the last 7 days
- **Redacted reports** (on by default) — exports leave out fingerprint, bootloader, baseband, build host and app paths; no report ever contains an IP address
- **No network by default** — the latency check, the speed test and the update check are all off until you turn them on; with them off the app opens no connections at all
- **Offline build** — a second APK with no `INTERNET` permission, so Android itself stops it sending anything
- **Network activity** — lists every connection the app has made (time, host, bytes); memory only
- **Tracker scan** — finds 30+ known ad / analytics SDKs in your installed apps, on the phone
- **Permission changes** (opt-in) — shows which apps gained or lost sensitive access since the last audit
- **Encrypted storage** — the log, history, permission list and shop list are encrypted with a key held in the Android Keystore
- **App lock** (optional) — fingerprint, face or screen lock to open the app
- **Log retention** — keep the log 1, 7 (default) or 30 days; **Delete all stored data** in one tap
- **Hide network addresses** (on by default) — IPs, DNS servers, Wi-Fi name and carrier stay masked on screen until tapped
- **Keep history** (on by default, on-device and encrypted) — switch off to store no trend samples at all
- **Latency target of your choice** — your router only (default), Cloudflare, Quad9 or Google
- **Sensitive clipboard** — copied reports are hidden from the copy preview and cleared after a minute (or when you next return to the app)
- **Block screenshots** (on by default) — no screenshots, screen recording or Recents preview; switch off in Settings if you want to screenshot results
- **Signing fingerprint** in About, to check your copy came from this project
- **Check for updates** (off by default, full build only) — once a day at most, asks GitHub for the latest release tag; nothing about the phone is sent

**Tools**
- **Crashes and restarts** (Shizuku / root) — app crashes, ANRs, system restarts and kernel entries from the last 7 days
- **Health score** — 0–100 with every deduction listed (battery wear, storage, flash wear, heat, patch age, checkup failures), plus a saved baseline to compare against later
- **Speed tests** — CPU score (single / multi-core), memory bandwidth, storage speed, GPU stress test with throttling, charging power over a minute (spots bad cables)
- **Internet speed** — download, upload and bufferbloat (latency while busy), data-capped; optional self-hosted server
- **Wi-Fi signal** — live strength chart for finding dead spots
- **Most used apps (24 h)** — screen time per app on the Battery screen, the usual cause of fast drain (Usage Access)
- **Flash wear history** — wear readings are remembered when they change
- **Battery capacity over months** — one measured capacity per charge, charted
- **Plain-language health score** — tap any deduction for what it means and what to do
- **Home-screen widget** — battery level and temperature, charging state and RAM in use
- **History** — battery, temperature and RAM trends from up to 24 h of on-device samples
- **Load test** — 1 / 5 / 10 min CPU load with k-ops/s score and throttling detection (sustained % of peak)
- Vibration check, background monitor with a rotating log (5000 lines)
- **Reports** — share as text / JSON / file, save, or copy
- **Elevated access** (optional, off by default) — Shizuku or root for fuel-gauge health, per-core clocks, flash wear, wakeup sources and the system process list
- Theme: system / light / dark; English, Spanish, Portuguese (Brazil), French and German (per-app language on Android 13+)

## Privacy

See **[PRIVACY.md](PRIVACY.md)**.

Short version: everything stays on the device. The app makes no network connections unless you turn on the latency check, the speed test or the update check in Settings (all off by default). The offline APK cannot connect at all. The app asks for no camera, microphone, location, contacts or phone permissions. Certificates are made only when you tap Create and go only where you send them.

## Download

**[Latest release](https://github.com/ScoobyDouche/PhoneDiagnosticTool/releases/latest)** — grab `PhoneDiagnostic-vX.Y.Z.apk`, or `…-offline.apk` for the build with no internet permission (no latency check, internet speed test or update check). Allow install from unknown sources when prompted.

Release signing certificate SHA-256 (compare with More → About in the app, or `apksigner verify --print-certs`):

`4C:53:A7:F0:1E:20:1F:7B:FD:64:5C:9B:E5:53:A9:2C:79:D6:35:9D:8C:88:E4:A7:7D:1E:B2:4E:24:68:29:FF`

Each release APK also has signed build provenance; check a download with `gh attestation verify PhoneDiagnostic-vX.Y.Z.apk -R ScoobyDouche/PhoneDiagnosticTool`.

To be told about new versions, either turn on **Check for updates** in Settings, or track this repository with [Obtainium](https://github.com/ImranR98/Obtainium), which installs straight from GitHub Releases.

Releases are signed with a private release key (when the four GitHub secrets are configured). CI debug builds use a fixed keystore so they install over each other.

### Usage Access blocked after sideload (Android 13+)

Per-app storage needs **Usage Access**. On sideloaded apps Android treats this as a restricted setting:

1. **Settings → Apps → Phone Diagnostic**
2. **⋮** (top right) → **Allow restricted settings** (confirm with PIN / biometrics)
3. Back in the app: **Storage → Open Usage Access** and enable the toggle

Overall volume sizes work without this. Only the per-app breakdown needs it.

**CI artifacts** (Actions → **Build APK** → latest green run) expire after 14 days:

| Artifact | Contents |
|----------|----------|
| `PhoneDiagnostic-debug` | Debug-signed APKs (full and offline) |
| `PhoneDiagnostic-release-apk` | Release APKs (full and offline) |

## Where to get it

**[GitHub Releases](https://github.com/ScoobyDouche/PhoneDiagnosticTool/releases)** only. The app is not on Google Play, F-Droid or any other store; an APK from anywhere else did not come from this project. Releasing: **[docs/DISTRIBUTION.md](docs/DISTRIBUTION.md)**.

## Changelog

See **[CHANGELOG.md](CHANGELOG.md)**.

## Build from source

**Requirements:** JDK 17, Android SDK 35

```bash
git clone https://github.com/ScoobyDouche/PhoneDiagnosticTool.git
cd PhoneDiagnosticTool
# Optional: decode CI debug keystore for local parity
# base64 -d keystore/debug.keystore.b64 > keystore/debug.keystore
./gradlew test
./gradlew connectedFullDebugAndroidTest   # on a plugged-in phone: signing, verification, navigation
./gradlew assembleDebug
./gradlew assembleRelease   # R8 + shrink; signs if RELEASE_* env is set
```

CI runs tests, lint and the debug/release APK builds on every push and pull request.

## Permissions

| Permission | Why |
|------------|-----|
| `INTERNET` | Optional latency check, on-demand speed test and opt-in update check only (not in the offline build) |
| `ACCESS_NETWORK_STATE` | Detect connection type; DNS and link details |
| `ACCESS_WIFI_STATE` | Wi-Fi link speed, band, signal |
| `VIBRATE` | Vibration hardware check under Tools |
| `USE_BIOMETRIC` | Optional app lock (system fingerprint / face prompt) |
| `MODIFY_AUDIO_SETTINGS` | Route the Phone checkup's test tone to the earpiece |
| `PACKAGE_USAGE_STATS` | Per-app storage (user must grant Usage Access) |
| `QUERY_ALL_PACKAGES` | List installed apps for the storage breakdown and Privacy audit (Android 11+) |
| `REQUEST_DELETE_PACKAGES` | Uninstall from storage detail |
| `FOREGROUND_SERVICE` / `SPECIAL_USE` | Optional background monitor |
| `POST_NOTIFICATIONS` | Background monitor notification (Android 13+) |
| `RECEIVE_BOOT_COMPLETED` | Resume the background monitor after a reboot, only if it was on |
| `moe.shizuku.manager.permission.API_V23` | Optional elevated access via Shizuku (off by default) |

Camera details and sensors use system APIs without requesting the CAMERA permission. The checkup's camera tests hand off to the phone's own camera app, which takes the photo; this app only shows the small preview it hands back and then discards it.

## Tech

- Kotlin · Jetpack Compose · Material 3
- ViewModel + StateFlow
- Checkup certificates: Android Keystore key attestation (P-384), verified offline against Google's attestation roots
- English, Spanish, Portuguese (Brazil), French and German
- Min SDK 26 · Target / compile SDK 35
- Version **1.7.0**

Diagnostics stay on-device only: a rotating log, 24 h metric history and the checkup results live in internal storage. The app opts out of Android cloud backup and device transfer (`allowBackup="false"`).

## License

[MIT](LICENSE)
