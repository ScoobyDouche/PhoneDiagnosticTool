# Changelog

All notable changes to Phone Diagnostic Tool are documented here.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project follows a practical semantic versioning scheme for a single-app
Android project (`MAJOR.MINOR.PATCH`).

## [Unreleased]

### Changed
- README: new screenshots from 1.7.0, including the phone checkup, a
  certificate made by the release build and the certificate PDF; the
  used-phone features lead the feature list.

### Fixed
- Spanish, French and Portuguese plurals gain the "many" form their
  languages use for large numbers.
- German: smoother wording in three strings.
- Removed five strings no screen used any more, and three unused imports.

## [1.7.0] — 2026-12-19

Installs over 1.6.1 in place. No new permissions. Every new feature that
connects or stores something is off until you turn it on.

### Added
- **Checkup certificate** (More → Checkup certificate): a one-page PDF of the
  phone's condition for a buyer, plus a signed file. Each certificate is signed
  by a fresh key in the phone's secure hardware, and Android's key attestation
  ties that key to these exact contents, to the official app and to a verified
  boot. Anyone with the app can check a certificate offline: it says whether it
  is genuine and unedited, and why not when it is not.
- **Shop mode** (Settings, off by default): shop name, contact line and logo on
  certificates, a label (stock number) per phone, and an encrypted list of
  every phone you certify, exportable as CSV.
- **Check for updates** (Settings → Network, off by default, full build only):
  once a day at most, asks GitHub for the latest release and shows a banner on
  Overview. Listed on the Network activity screen like every connection.
- **Battery capacity over months**: one measured capacity per charge, shown as
  a chart on the Battery screen.
- **What this means**: tap any line of the health score for a plain-language
  explanation and what to do.
- **GPU stress test** on the Speed tests screen: a minute of heavy graphics
  load, with sustained performance and temperature.
- **Shop mode on the shop's phone**: a certificate made on a customer's phone
  and checked on the shop's phone can be added to the shop's list (with the
  shop's own reference) and re-issued as a PDF in the shop's branding. The
  signed file is passed on unchanged, so the verification code still matches.
- **Five more checkup tests**: back and front camera (through the phone's own
  camera app, so still no camera permission), Wi-Fi, Bluetooth, and a
  10-minute screen-on battery drain test whose %/hour goes on the certificate.
- **Portuguese (Brazil), French and German** translations.
- **Spanish** translation of the whole app (all translations machine-assisted; corrections
  welcome). On Android 13+ the language can be chosen for this app alone in
  system Settings → Apps → Phone Diagnostic → Language. Exported reports stay
  in English so they read the same for anyone.

### Changed
- Internals: MainActivity split into a screen router and an export helper.
- Releases carry signed build provenance (`gh attestation verify`).
- On-device tests for signing, verification and navigation.

## [1.6.1] — 2026-12-07

Installs over 1.6.0 in place. No new permissions.

### Changed
- Light theme is easier on the eyes: a soft grey page with off-white cards
  instead of pure white, also when using wallpaper colours (Android 12+).

## [1.6.0] — 2026-12-07

Installs over 1.5.0 in place. One new permission (`USE_BIOMETRIC`, for the
optional app lock; no prompt). Your existing settings are kept: the new
private defaults apply to settings you never changed.

### Changed — easier to find things
- Overview has quick buttons for Phone checkup, Speed tests, Privacy audit
  and Network.
- Settings are grouped into cards: Privacy and security, Network, Data on
  this phone, Background and shortcuts, Appearance, Elevated access.

### Fixed
- The internet speed test and Wi-Fi signal chart no longer stop when their
  card is scrolled off screen; the tracker scan keeps its results the same way.
- App lock now asks again after Android has closed the app in the background.
- Permission changes stay listed until you tap "Mark as reviewed", instead
  of disappearing on the next refresh.

### Changed — private by default
- The latency check is now **off** by default and targets **your router**
  by default. Existing installs keep whatever they had chosen.
- **Block screenshots** and **Hide network addresses** are now on by default.
- The diagnostic log and metric history are encrypted on disk (AES-GCM, key
  wrapped by the Android Keystore). Older plain-text files are re-encrypted.
- More tab regrouped into Diagnostics, Tests, Privacy, Report and App.
  Storage speed moved from Tools to the new Speed tests screen.

### Added
- Offline build flavour: a second APK without the INTERNET permission.
- Network: internet speed test (download, upload, 4 streams, warm-up
  excluded) with bufferbloat grade. Off by default, separate switch, runs
  only on tap, capped at 260 MB (35 MB plus a confirmation on metered
  connections). Optional self-hosted server (https, Cloudflare-compatible).
- Network: live Wi-Fi signal chart.
- Network activity screen: every connection the app made, in memory only.
- Speed tests screen: CPU score (single / multi-core), memory bandwidth,
  storage speed, charging power test.
- Battery: most used apps in the last 24 h (Usage Access).
- Privacy: on-device tracker scan of installed apps; opt-in "Remember app
  permissions" to show which apps gained or lost access since last audit.
- Settings: app lock (biometrics / screen lock), log retention (1 / 7 / 30
  days), delete all stored data.
- Storage: flash wear readings remembered when they change.
- About: SHA-256 of the signing certificate; releases print it in the notes.

## [1.5.0] — 2026-11-21

### Added
- Hardware and platform screen: every screen the phone has, biometric
  readers, NFC / UWB / eSIM / infrared, Wi-Fi bands, positioning chip model,
  SIM slots, Vulkan and OpenGL ES versions, audio latency, vibration motor,
  memory page size, Treble and seamless-update support. Included in reports.
- Sensors: all 42 standard sensor types are named (hinge angle, heading,
  uncalibrated and limited-axes variants ...) and vendor sensors take their
  name from the type string instead of showing "Type 65587". Readings carry
  units, a card shows which standard sensors are fitted or missing, and the
  live view shows the measured event rate and every value the sensor reports.
- CPU: chip maker and model, core designs decoded from the CPU ID registers
  (e.g. 4× Cortex-A510 + 3× Cortex-A710 + 1× Cortex-X2) and instruction-set
  features.
- Battery: time to full, remaining energy and Battery Saver state.
- Privacy audit: device checks (screen lock, encryption, bootloader, patch
  age, USB and wireless debugging, developer options, VPN, Private DNS,
  location services, camera/mic switches); enabled keyboards listed as
  special access; apps not installed from a store or without a launcher icon
  are marked, and listed first when they also hold special access.
- Settings: "Hide network addresses" masks IPs, DNS servers, Wi-Fi name and
  carrier on the Network screen until tapped; "Keep history" can be turned
  off, which deletes stored samples.
- Themed (monochrome) launcher icon.
- **Phone checkup** (More → Phone checkup): guided hardware tests for buying
  or selling a used phone — touch grid, multi-touch, display colours and dead
  pixels, loudspeaker, earpiece, vibration, flashlight, volume buttons,
  proximity, light and motion sensors, charging port and headphones. Results
  go into reports. The microphone is deliberately not tested (it would need
  the microphone permission).
- **Health score** on the Overview: 0–100 with every deduction listed
  (battery wear, storage, flash wear, heat, patch age, checkup failures), and
  a saved baseline to compare against later. Included in reports.
- **Measured battery capacity**: the real full capacity, worked out from the
  charge counter over a 20 %+ charge. No special access needed.
- **Crashes and restarts** (Shizuku / root): app crashes, native crashes,
  ANRs, system restarts and kernel entries from the last 7 days.
- Privacy audit: user-installed CA certificates, organisation management and
  work profile, open Wi-Fi, apps exempt from battery optimisation, and a
  summary card. With Shizuku / root: apps that can draw over other apps,
  install apps or read usage, and which apps used the camera, microphone or
  location in the last 7 days.
- Network: internet-verified, captive-portal and IPv6 checks; a Private DNS
  hostname that is set but not working is called out.
- Storage test: synced random 4 KB write IOPS.
- Load tests can be cancelled.
- Home-screen widget with battery, temperature and RAM.
- The background monitor resumes after a reboot or app update if it was on.

### Fixed
- Exported reports contained the router's IP address when the latency check
  targeted the router, and a failed check could put the probed address in
  the report's status line. Reports now never contain an IP address.
- Live CPU clocks were labelled with the wrong core number whenever a core
  was offline, and every core's bar was scaled to the little cluster's peak,
  so big cores read as permanently maxed out. The frequency range likewise
  showed the little cluster's maximum rather than the chip's.
- Opening a sensor whose wake-up and non-wake-up variants share a name
  could stream the wrong one.
- Thermal zones below 0 °C reported in millidegrees were dropped.
- Clearing a copied report used to do nothing once you had left the app,
  because Android 10+ hides the clipboard from background apps. It is now
  cleared after a minute if the app can still see it, or the next time you
  return to the app — never by wiping something you copied since.
- A Shizuku or root command that hung (for example `su` waiting on its
  grant prompt) could stall every refresh; the 4-second timeout now applies.
- A cancelled latency burst no longer counts the probes that never ran as
  packet loss.

### Changed
- With Shizuku or root enabled, nodes the device does not have are no longer
  re-read through the elevated shell on every refresh. This removed a couple
  of dozen process launches every three seconds.
- Fuel-gauge capacity and cycle count are read at most once a minute, and not
  at all by the background monitor, load test and Quick Settings tile.
- Sensors are only sampled while the sensor list is on screen, not behind
  the live sensor view.
- Redacted reports also leave out the app's own storage paths.
- A report shared as a file is deleted from the cache on next launch.
- Log lines carry the date as well as the time.
- Cleartext HTTP is disabled for the app (it never used any).

### Permissions
- `RECEIVE_BOOT_COMPLETED` — only to resume the background monitor if it
  was on.
- `MODIFY_AUDIO_SETTINGS` (normal, no prompt) — routes the checkup's test
  chime to the earpiece.

### Internal
- Lint runs again and is part of CI; dropped unused instrumentation-test
  dependencies and SDK checks that minSdk 26 made unreachable.

## [1.4.0] — 2026-10-28

### Added
- Deeper diagnostics: CPU clusters, governors, available frequencies and
  online cores; kernel memory (cached, buffers, active, swap, ZRAM);
  SELinux mode, debuggable build and build tags; sensor reporting mode,
  wake-up and batching; camera ISO / exposure ranges, flash, capabilities
  and physical cameras; readable thermal zone names. All are included in
  text and JSON reports.
- Screens keep their scroll position when you back out of a submenu.
- Privacy audit screen: apps holding camera, microphone, location,
  contacts, SMS, call log and other sensitive grants, plus apps with
  accessibility, notification-listener or device-admin access, and a
  "This app" card explaining each of the tool's own permissions.
- Reports can leave out device identifiers (fingerprint, bootloader,
  baseband, build host, kernel build line); on by default.
- Latency target setting: Cloudflare, Quad9, Google, or the router only.
- Copied reports are marked sensitive and cleared after a minute.
- Optional "Block screenshots" setting (FLAG_SECURE).
- Battery charger rating, drain rate and estimated time left; capacity
  health and cycle count in reports.
- Flash storage type and JEDEC wear / spare-block status.
- System activity: awake vs deep-sleep time, last wake reason and top
  wakeup sources.
- Android thermal status and headroom on the Thermals screen; load test
  reports sustained throughput and flags throttled runs.
- Media codecs screen: hardware vs software playback and recording per
  format, with max resolution and frame rate.
- Display modes and HDR peak brightness; Wi-Fi standard; cellular
  generation and signal (no permission, no cell identifiers); security
  patch age and StrongBox / hardware keystore support.
- Gradle wrapper (`./gradlew`), so the build instructions work as written.

### Changed
- More tab is more compact: links are grouped per section and the six
  export actions are one card of buttons.
- The latency check now defaults to Cloudflare (1.1.1.1) instead of
  Google (8.8.8.8).

### Fixed
- CPU topology is derived from each cluster's peak clock instead of the
  current clocks, and governors / frequencies cover every cluster rather
  than stopping at the first offline core.
- Background monitor, Quick Settings tile and live refresh no longer
  re-read kernel memory stats on every sample.

## [1.3.2] — 2026-10-27

### Fixed
- Serialise live / refresh / elevated collection with a `Mutex` so concurrent
  collects cannot race on report state or the elevated shell reference.
- Re-sync the background-monitor Settings toggle when returning to the app
  after stopping the monitor from the notification.
- Only track successfully registered sensor listeners for cleanup.
- Document battery current sign convention and show charging/discharging
  direction next to the mA reading.

## [1.3.1] — 2026-10-26

### Security
- **Private release key now in use.** GitHub Releases from this version onward
  are signed with the private release keystore (the four `RELEASE_*` secrets).
  The workflow continues to refuse a public-key fallback unless
  `allow_public_key_signing` is explicitly ticked on a dispatch. Existing users
  on public-key builds must uninstall once before installing a private-key
  build.

### Changed
- Dependency refresh (kept compatible with AGP 8.7.2 + compileSdk 35):
  - Compose BOM **2024.10.01 → 2025.10.01**
  - Kotlin **2.0.21 → 2.1.21**
  - `core-ktx` 1.15.0 → 1.16.0
  - Lifecycle 2.8.7 → 2.9.4
  - `activity-compose` 1.9.3 → 1.10.1
  - Coroutines 1.9.0 → 1.10.2
- README tightened and updated for private-key signing and 1.3.1.
- Security audit doc updated: finding 1b marked resolved.

### Fixed / Internal
- Unit tests expanded: `BatteryInfo.powerWatts` edge cases (null current,
  non-positive voltage, charging vs discharging polarity, zero current).

## [1.3.0] — 2026-10-06

### Added
- **Connectivity & audio** on Overview: NFC and Bluetooth present/on, connected
  audio device kinds (no Bluetooth name/address).
- **Security**: verified-boot, bootloader lock, encryption where exposed.
- Network detail and latency burst (min/avg/max/jitter/loss).

### Changed
- Background monitor samples only battery and memory.
- Storage speed read figure labelled *may be cached*.

## [1.2.1] — 2026-09

### Fixed
- Document Android 13+ restricted-settings path for Usage Access after sideload.

## [1.2.0] — 2026-09

### Added
- Optional elevated access via Shizuku or root for gated sysfs diagnostics.

## Earlier

See git tags and prior release notes on GitHub Releases for 1.1.x and 1.0.0.
