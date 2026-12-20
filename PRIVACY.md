# Privacy Policy — Phone Diagnostic Tool

**Last updated:** 2026-12-07

Phone Diagnostic Tool is designed to be privacy-first.

## Summary

- All device diagnostics run **on your device**.
- There are **no accounts**, **no analytics SDKs**, and **no crash-reporting SDKs** in the app.
- The app makes **no network connections by default**. The latency check, the speed test and the update check are all off until you turn them on.
- An **offline build** has no internet permission at all.

## Data we collect

**We do not collect, transmit, or store your personal data on any server operated by this project.**

The app reads standard Android system APIs on-device to show:

- Device model and build information
- CPU / GPU / memory / storage / display metrics
- Battery status
- Network type and (if enabled) latency
- Whether NFC and Bluetooth are present and switched on (never the Bluetooth
  name or address), and which kinds of audio device are connected
- Verified-boot, bootloader-lock and encryption state, where Android exposes it
- Which installed apps hold sensitive permissions or special access, and which
  are exempt from battery optimisation (Privacy audit screen)
- How many user-installed CA certificates exist (only the count, never the
  certificates), whether the device or a work profile is managed by an
  organisation, and whether the current Wi-Fi network is encrypted
- Cellular generation and signal strength, read without any phone or location
  permission and without cell tower or location identifiers
- Hardware features (biometric readers, NFC, UWB, eSIM, Wi‑Fi bands, infrared),
  the number of screens and SIM slots, audio and graphics capabilities, and the
  model of the satellite-positioning chip. The chip model is a device fact
  Android reports without a location permission; **no position is ever
  requested or read**
- Device settings that affect privacy (Privacy audit screen): whether a screen
  lock is set, whether USB or wireless debugging and developer options are on,
  whether location services, a VPN or Private DNS are in use. Only the on/off
  state is read
- Which keyboards are enabled, and for apps you installed, whether they came
  from an app store and whether they have a launcher icon

That information stays on your phone unless **you** choose to share or export a report.

## Network access

Permissions:

- `INTERNET` — used only for the optional latency probe, the on-demand speed test and the optional update check
- `ACCESS_NETWORK_STATE` — used to detect connection type (Wi‑Fi, cellular, etc.), plus DNS servers and IP addresses shown on the Network screen
- `ACCESS_WIFI_STATE` — used to read the current Wi‑Fi link speed, band and signal strength on the Network screen
- `QUERY_ALL_PACKAGES` — used to list installed apps so the storage screen can show which ones are using space, and so the Privacy audit can show which apps hold sensitive permissions

On Android 11 and newer the system hides the installed-app list from apps
that do not hold `QUERY_ALL_PACKAGES`, which is why the per-app storage
breakdown and the Privacy audit need it. The list is read on demand, shown on screen, and never
leaves the device — it is not written to the diagnostic log, not included in
an exported report, and not transmitted anywhere.

The Network screen reads this device's own interface addresses and the active
network's DNS settings. That is displayed locally and never uploaded. MAC
addresses are deliberately not shown. With **Hide network addresses** on in
Settings, IP addresses, DNS servers, the Wi‑Fi name and the carrier are masked
on that screen until you tap to reveal them. The Wi‑Fi network name is only visible if
you have granted a location permission to this app — it does not request one, so
it normally shows as hidden.

When **Network latency check** is enabled (off by default), the app measures how long a TCP connection takes to open to port 53 of the target you pick in Settings: **your router only** (default), which keeps the check on your local network, or Cloudflare `1.1.1.1`, Quad9 `9.9.9.9` or Google `8.8.8.8`. Only the connection is opened; no DNS query or other data is sent, and no diagnostic report is uploaded.

The **Internet speed** test has its own switch in Settings (off by default) and then runs only when you tap it. It downloads and uploads filler bytes to and from Cloudflare's public speed-test service (`speed.cloudflare.com`), or a self-hosted server you enter, for about 8 seconds each way. To measure bufferbloat it also times a few TCP connections to the same server; nothing is sent on those. The requests carry a generic user agent and nothing about the phone; Cloudflare sees your public IP address, as with any connection. Data use is capped (about 260 MB on Wi‑Fi, 35 MB on a metered connection, where the app asks first). Results are shown on screen only: they are not saved, logged or put in reports.

When the latency check is disabled, the app does not open network connections for diagnostics — including the repeat-probe button on the Network screen, which is unavailable while it is off.

**Check for updates** (Settings → Network, off by default, full build only) asks GitHub's public API (`api.github.com`) for the tag of the latest release, at most once a day when the app opens, or when you tap **Check now**. The request carries a generic user agent and nothing about the phone or the installed version; GitHub sees your public IP address, as with any connection. The version comparison happens on the phone. Only the newest tag seen is stored, so the Overview can show "Version X is available".

**Network activity** (More → Network activity) lists every connection the app has opened: time, purpose, host and bytes. The list is kept in memory only and is gone when the app closes.

The **offline build** (`…-offline.apk`) is the same app without the `INTERNET` permission, so Android refuses any connection it tries to open.

## Elevated access (optional, off by default)

The app can optionally read a few extra hardware values — the battery fuel
gauge, per-core CPU clocks on locked-down devices — that Android otherwise
keeps behind sysfs permissions an ordinary app cannot get. This is **off by
default** and only takes effect if you turn it on in Settings and choose a
backend:

- **Shizuku** — the app talks to the Shizuku manager (which you install and run
  separately) to execute small read-only shell commands as the shell user. This
  needs the `moe.shizuku.manager.permission.API_V23` permission and grants
  nothing unless Shizuku is present and you approve this app inside it.
- **Root** — the app runs the same read-only commands through `su`.

In both cases the commands are limited to reading diagnostic values (e.g.
`cat`-ing a sysfs node for storage wear or wakeup sources, or `cmd appops
query-op` / `dumpsys appops` for the Privacy audit's overlay, app-install and
usage-access lists and its recent camera / microphone / location use), the results are shown on-device exactly like every
other reading, and **nothing about this is transmitted anywhere**. No elevated
access is used, requested, or bound while the feature is set to Off.

## On-device storage

Kept in the app's private internal storage:

- a **rotating diagnostic log**, capped at 5000 lines and by default 7 days (1, 7 or 30 in Settings)
- a **metric history** of battery, temperature and RAM samples, capped at 24 hours
- only if you turn on **Remember app permissions**: the list of which apps held which sensitive access at the last Privacy audit (deleted when you turn it off)
- the **phone checkup** results (pass / fail per test, and the drain figure), until you tap Reset
- small settings-style values: the health baseline, the measured battery capacity (one figure per charge, up to about two years) and flash wear readings when they change
- only in **Shop mode**: your shop name, contact line and logo, and the list of phones you certified (date, label, model, score, battery health, checkup result, verification code)

The log, history, permission list and shop list are **encrypted** with AES-256-GCM. The
key is random, and stored only wrapped by a key kept in the Android Keystore
(hardware-backed where the phone supports it), which never leaves it.

**Delete all stored data** in Settings removes all of it at once, along with any
exported report still in the cache. Everything is removed when the app is
uninstalled. Turning off **Keep history** in Settings deletes the metric
history and stops samples being stored. The app sets `allowBackup="false"` and excludes all of its data
from cloud backup and device-to-device transfer, so neither file leaves the
phone through Android's backup system.

## On-demand checks that read other apps

- **Tracker scan** (Privacy screen) reads the component and metadata names your
  installed apps declare and matches them against a list of ad and analytics
  SDKs built into the app. Nothing is downloaded or sent, and results are not stored.
- **Most used apps** (Battery screen) reads screen time per app for the last
  24 hours through Usage Access, only when you tap, and shows it on screen only.

## App lock

With **App lock** on, the app asks for your fingerprint, face or screen lock
when it opens and after 30 seconds in the background. It uses the system's own
prompt; the app never sees your biometrics or PIN.

## Sharing and export

If you use Share, Save or Copy, a text or JSON report is handed to the Android
share sheet, the system file picker, or the clipboard. "Share as file" writes
one report into the app's private cache and grants the app you choose temporary
read access to that single file; the previous export is deleted each time, and
the last one is deleted the next time the app is opened.
Where that data goes next is controlled by **you** and the app you pick.

By default, exported reports leave out the build fingerprint, bootloader and
baseband versions, build host, the kernel build line and the app's own storage
paths, which together identify one exact device build. You can turn this off in
Settings. Reports never contain IP addresses (including your router's, when the
latency check targets it), Wi‑Fi network names, DNS servers, carrier details,
the list of installed apps or the results of the Privacy audit.

A copied report is marked sensitive, so Android 13+ hides it from the copy
preview and keyboard suggestions, and the app clears it from the clipboard
after a minute if it is still there. Android 10 and newer stop apps that are
in the background from reading the clipboard, so if you have left the app by
then it cannot tell whether the report is still there; rather than risk wiping
something you copied since, it clears the report the next time you return to
the app.

## Camera test in the Phone checkup

The camera checks open the phone's own camera app. That app takes the photo
and hands back a small preview, which this app shows so you can judge it and
then discards: it is kept in memory only and never saved, shared or put in a
report. This app still has no camera permission. Whether the camera app also
keeps its own copy depends on that app; most do not for this kind of request.

## Checkup certificates

A **checkup certificate** (More → Checkup certificate) is made only when you
tap Create. It contains: the phone's make, model, Android version and security
patch; the health score and its deductions; battery health, cycles and
capacity; storage size, used space and flash wear; bootloader lock and
encryption state; the checkup results; and, if you typed them, a label and
(in shop mode) your shop name and contact line. It never contains the IMEI,
serial number, phone number, accounts, installed apps or any network detail.

The signed file also carries the Android **key attestation** certificate chain
for a key made for that one certificate. Android writes that chain; it states
the phone's verified-boot state, bootloader lock, OS and patch level, the
system image's hash, and which app made the key. It has no IMEI or serial
number, but Android's attestation certificates are shared by a group of
phones and rotated over time, so certificates made on the same phone around
the same time can be recognised as coming from the same phone. The key is
deleted from the phone as soon as the certificate is signed.

Nothing is sent anywhere: the PDF and file go only where you share or save
them. Checking a certificate you received happens on the phone, offline.
Google's list of withdrawn attestation keys is online only, so it is not
consulted.

**Block screenshots** (on by default) stops screenshots and screen
recording of the app and hides its preview in Recents.

## Children

The app is not directed at children and does not knowingly collect data from children.

## Changes

If this policy changes, we will update this file in the repository and the in-app About section when practical.

## Contact

Open an issue on the project GitHub repository for privacy questions.
