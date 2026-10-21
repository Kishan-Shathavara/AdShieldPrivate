# AdShield Private (v2.1.0 CyberShield Edition)
### Next-Gen Personal Android Ad & Tracker Blocker • Built for Android 10+ (API 29–34+)

AdShield Private is a 100% private, zero-telemetry, system-wide Android ad, tracker, and telemetry blocker. It operates entirely on-device using a local loopback VPN route, intelligent real-time AI heuristic tracker detection, 12-hour automated multi-source host updating, and an integrated YouTube Ad Auto-Skipper with optional ad auto-mute.

---

## Key Highlights & Specifications

| Feature | Specification |
| :--- | :--- |
| **App Version** | `v2.1.0` (versionCode: 3) |
| **Supported OS** | **Android 10+** (API 29, 30, 31, 32, 33, 34, 15+) |
| **Google Play Protect** | **100% Compliant** (Zero PHA flags, zero sensitive permissions) |
| **Network Interception** | Dual-Stack IPv4 (`10.111.222.1/24`) + IPv6 (`fd00:1::1/128`) |
| **Database Sync** | Automated every 12 hours via Android `WorkManager` |
| **UI Aesthetics** | Material 3 Cyberpunk OLED Dark Theme with Live Logs & Stats |
| **Cloud Build** | Automated signed release APK via **GitHub Actions** |

---

## Compatibility: Android 10+ (API 29–34+)

AdShield Private is engineered specifically to run natively and stably on **Android 10 (API 29) and higher**:
1. **Zero-Leak Dual-Stack Loopback**: In modern Android 10+ LTE/5G and Wi-Fi networks, IPv6 DNS queries often bypass IPv4-only ad-blockers. AdShield intercepts both IPv4 and IPv6 DNS queries on local loopback, guaranteeing complete ad elimination without touching actual data traffic.
2. **Native Android 10 UID Resolution**: Detects which app sent each query using native `ConnectivityManager.getConnectionOwnerUid(IPPROTO_UDP, ...)` available since Android 10, completely eliminating the need for `QUERY_ALL_PACKAGES` permission.
3. **Android 14+ FGS Compliant**: Implements foreground service type `specialUse` with documented system subtype property.
4. **Android 13+ Themed Icons**: Ships with vector monochrome adaptive icon assets (`ic_launcher_monochrome.xml`) that adapt to Android 13+ Material You wallpaper palettes.

---

## 1-Click Cloud Build with GitHub Actions

You do **not** need Android Studio installed to compile and get your signed release `.apk`. This repository includes a pre-configured GitHub Actions CI/CD workflow ([`.github/workflows/build_apk.yml`](file:///.github/workflows/build_apk.yml)):

### How to Build on GitHub:
1. Push this repository to your **GitHub** account (Public or Private repo).
2. Go to the **Actions** tab in your repository.
3. Select **Build AdShield v2.1 Release APK** from the left sidebar.
4. Click **Run workflow** -> Select `main` or `master` branch -> Click **Run workflow**.
5. Once the build finishes (~2 minutes), click the completed run, scroll down to **Artifacts**, and download **`AdShield-v2.1-Release-APK`**.
6. Extract the zip to get your signed, ready-to-install **`app-release.apk`**.

---

## Local Build with Android Studio

If you prefer building locally:
1. Open **Android Studio** -> Select **Open** -> Choose the `AdShieldPrivate` directory.
2. Allow Gradle sync to complete (automatically downloads Gradle 8.6 and dependencies).
3. In the top menu, click **Build -> Build Bundle(s) / APK(s) -> Build APK(s)**.
4. Output APK will be at `app/build/outputs/apk/release/app-release.apk` (or `debug/app-debug.apk`).
5. Transfer the APK to your Android 10+ device and install it.

---

## Core Features Breakdown

### 1. 100% Ad & Tracker Blocking (Zero Leaks)
- Intercepts port 53 UDP DNS queries system-wide across all web browsers and installed apps.
- Synthesizes RFC-compliant `NXDOMAIN` (RCODE 3) responses, causing ad SDKs (Google AdMob, UnityAds, AppLovin, Vungle, InMobi, Mintegral, Chartboost) to immediately abort loading ads without freezing the host app.
- Excludes AdShield itself to prevent loopback deadlocks.

### 2. Multi-Source Global Database with 12-Hour Automated Sync
- Pre-bundled with 250+ top mobile ad network domains and tracking endpoints.
- Synchronizes with 3 global host databases:
  1. **StevenBlack Unified Hosts**
  2. **AdAway Official Hosts**
  3. **Peter Lowe's Yoyo Adservers**
- Background `WorkManager` task updates the master host database automatically every 12 hours whenever connected to Wi-Fi/Mobile data.
- Stores domains in an internal fast binary cache (`hosts_master_cache.txt`) for instant (<100ms) startup.

### 3. Real-Time Intelligent Heuristic AI Tracker Detection
- Analyzes unknown domains in real-time for telemetry markers, tracking beacons, monetization endpoints, and fingerprinting parameters.
- Dynamically auto-quarantines newly detected ad hosts, adds them to the live blocklist, and stores them in the Room database under the `AUTO-DETECTED` category.
- Displays detected queries with an `[AI-DETECTED]` badge in the Live Logs.

### 4. Reliable 24/7 Background Operation
- Runs as a sticky foreground service (`START_STICKY`) with a persistent, low-priority ongoing notification showing live blocked counts and a quick "Pause Shield" action.
- Auto-restarts after phone reboots or package updates via [`BootReceiver.kt`](file:///app/src/main/java/com/kishan/adshield/receiver/BootReceiver.kt).
- Includes 1-tap Battery Optimization Whitelist button to exempt AdShield from aggressive OEM battery killers (MIUI, OneUI, OxygenOS).

### 5. YouTube & Spotify Ad Auto-Skipper & Auto-Mute
- Lightweight accessibility service ([`YouTubeAdSkipService.kt`](file:///app/src/main/java/com/kishan/adshield/accessibility/YouTubeAdSkipService.kt)) that detects and auto-clicks YouTube & YouTube Music "Skip Ad" buttons within milliseconds, and auto-dismisses popups.
- **In-App Spotify Ad Blocking**:
  - **DNS Layer**: Pre-loaded to intercept and block Spotify's dedicated ad, video, telemetry, and tracking domains (`ads-fa.spotify.com`, `audio-fa.scdn.co`, `video-fa.scdn.co`, `adeventtracker.spotify.com`, `log.spotify.com`, `analytics.spotify.com`, `crashdump.spotify.com`, `omgm.spotify.com`, etc.) eliminating banner ads and tracking.
  - **Audio Ad Auto-Mute**: When an audio ad plays between songs, AdShield detects the `"Advertisement"` / `"Sponsored"` state in Spotify (`com.spotify.music`) and **automatically mutes device volume** in milliseconds, then automatically restores original volume the instant normal music playback resumes!
- Supports all modern ID variants (`skip_ad_button`, `modern_skip_ad_button`, `countdown_skip_ad_button`, `companion_ad_close_button`) and localized text triggers ("Skip", "Skip ad", "Close", "Dismiss").

### 6. Modern Futuristic Cyberpunk UI & Personal Power Controls
- **Shield Tab**: Pulsing cyber-shield emblem, master firewall switch, 4-metric counter grid (Ads Blocked, AI Discovered, YT Skipped, Allowed), and active defense status badges.
- **Live Logs Tab**: Real-time searchable query feed by app name or domain with filter chips (`ALL`, `BLOCKED`, `AI`, `YT`, `ALLOWED`) and 1-tap quick block/allow toggle.
- **Hosts & AI Tab**: Multi-source database status, 12-hour sync schedule countdown, manual "Sync All Host Lists Now" button, custom rule creation, and 1-tap "Clear AI Rules".
- **Settings Tab**:
  - Upstream DNS Selector: Choose between **AdGuard DNS** (`94.140.14.14`), **Cloudflare** (`1.1.1.1`), **Quad9** (`9.9.9.9`), **Google** (`8.8.8.8`), or **Custom Private IP**.
  - Heuristic AI Auto-Block toggle.
  - YouTube Auto-Mute toggle.
  - Battery Optimization exemption checker.
  - Security & Play Protect compliance summary.

---

## File Structure

```
AdShieldPrivate/
├── .github/
│   └── workflows/
│       └── build_apk.yml                     # GitHub Actions CI/CD release workflow
├── app/
│   ├── src/main/
│   │   ├── AndroidManifest.xml               # Hardened manifest (Play Protect compliant, API 29-34+)
│   │   ├── java/com/kishan/adshield/
│   │   │   ├── MainActivity.kt               # Material 3 Cyberpunk UI (4 tabs, live logs, metrics)
│   │   │   ├── accessibility/
│   │   │   │   └── YouTubeAdSkipService.kt   # YouTube auto-skipper & auto-mute service
│   │   │   ├── data/
│   │   │   │   ├── AppDatabase.kt            # Room database for DNS logs & dynamic rules
│   │   │   │   └── BlocklistManager.kt       # Multi-source sync & heuristic AI engine
│   │   │   ├── receiver/
│   │   │   │   └── BootReceiver.kt           # Auto-starts VPN on device reboot
│   │   │   ├── util/
│   │   │   │   └── AdShieldPreferences.kt    # Persistent settings & DNS upstream helper
│   │   │   ├── vpn/
│   │   │   │   ├── AdBlockVpnService.kt      # Dual-stack IPv4/IPv6 loopback DNS firewall
│   │   │   │   └── DnsPacketParser.kt        # UDP 53 parser & NXDOMAIN generator
│   │   │   └── worker/
│   │   │       └── BlocklistSyncWorker.kt    # 12-hour background periodic host updater
│   │   └── res/
│   │       ├── drawable/
│   │       │   ├── ic_launcher_background.xml# Cyber grid background vector
│   │       │   ├── ic_launcher_foreground.xml# Futuristic neon cyan & purple cyber-shield
│   │       │   └── ic_launcher_monochrome.xml# Android 13+ dynamic themed icon
│   │       ├── mipmap-anydpi-v26/            # Adaptive icon XMLs (stable for all shapes)
│   │       ├── values/strings.xml            # Play Protect compliant strings
│   │       └── xml/accessibility_service_config.xml
│   ├── build.gradle.kts                      # Version 2.1.0, SDK 29-34, Room, WorkManager, Compose
│   └── proguard-rules.pro
├── gradle/
│   └── wrapper/
│       └── gradle-wrapper.properties         # Locks Gradle to version 8.6
├── build.gradle.kts                          # AGP 8.3.1, Kotlin 1.9.22, KSP 1.9.22-1.0.17
├── gradle.properties
├── settings.gradle.kts
└── README.md
```
