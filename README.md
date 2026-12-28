<p align="center">
  <img src="docs/assets/playstore_icon.jpg" width="128" height="128" alt="AdShield Private Logo" />
</p>

# AdShield Private

A personal, no-telemetry Android ad blocker:

- **DNS sinkhole VPN** - a local VPN that only captures DNS (IPv4 + IPv6). Blocked names get NXDOMAIN; everything else goes out over DNS-over-HTTPS (HTTP/2) with an optional strict mode.
- **On-device ML risk scorer** - a pure-Kotlin, 100% offline logistic regression model (`OnDeviceRiskModel.kt`) layered behind blocklists and heuristics for unknown domains & URLs, with tunable sensitivity (`Relaxed` / `Balanced` / `Strict`) and human-readable risk reasons in Traffic logs and the Quarantine screen.
- **Auto reset network** - optional toggle that cycles Airplane Mode (or Mobile Data / Wi-Fi when Shizuku/Root is active) when mobile network or validated internet drops (ignored on Wi-Fi), with selectable wait/off delays (`5 / 10 / 15 / 20 / 30 / 45 s`), retry cap, daily counter, quiet notification, and a **Test reset** button.
- **Optional Shizuku Support** - single master toggle under **ENGINE** that activates silent privileged mode when Shizuku is installed and running (works normally without Shizuku).
- **Private-repo in-app updater** - uses build-time `UPDATE_TOKEN` (`BuildConfig.GITHUB_UPDATE_TOKEN`), DoH DNS fallback, 12-hour update notifications, direct APK download with SHA-256 verification, and `FileProvider` install launch.
- **Ad skipper** (accessibility service) for YouTube, YouTube Music, Spotify, Twitch and SoundCloud: skips skippable ads, swipes past Shorts ads, closes companion banners, runs YouTube's *My Ad Center* block flow, auto-mutes unskippable ads.
- Pop-up / redirect protection via DNS feeds and Web Shield sandbox; system-wide Link Guardian phishing shield; optional (experimental) Facebook/Instagram sponsored-post skipper.
- Compose UI (split into per-tab files with `MainViewModel`), Room, WorkManager (12-hour list sync), local-only crash log viewer, Quick Settings tiles, boot auto-start, and debug LeakCanary.

> Honest limits: DNS blocking can't remove in-stream video ads served from the same hosts as the video (that's what the skipper is for), apps with their own hardcoded DNS/DoH bypass it, and Android's *Private DNS -> custom hostname* mode bypasses it (the app warns you). Permissions held: VPN, accessibility (content access, scoped to the 5 media apps), `QUERY_ALL_PACKAGES` (bypass picker), notifications, boot.

## Build (GitHub Actions)

1. Push to GitHub (keep the repo **private**).
2. One-time: create a signing key and store it as repository secrets - this is what lets every new build install *over* the old one without losing settings:
   ```bash
   keytool -genkeypair -v -keystore adshield.jks -alias adshield_key -keyalg RSA -keysize 2048 -validity 10000
   base64 -w0 adshield.jks        # copy output -> secret KEYSTORE_B64
   # secrets KS_PASS and KEY_PASS = the passwords you chose. Never commit the .jks.
   ```
3. Every push to `main`/`master` builds a signed APK, runs lint and unit tests, and **automatically publishes it to Latest GitHub Releases** with SHA-256 checksum and Android 10+ download/install instructions (also supported on manual `workflow_dispatch`, where `publish_release` defaults to `true`). GitHub Actions run on Node.js 24 (`checkout@v6`, `setup-java@v5`, `upload-artifact@v7`, `download-artifact@v8`).

Local build: JDK 21 + Gradle 9.9.4 -> `./gradlew assembleRelease` (signed with the debug key unless `app/release.keystore`, `KS_PASS`, `KEY_PASS` are set). Unit tests: `./gradlew testDebugUnitTest --no-daemon`. Lint: `./gradlew lintRelease --no-daemon`.

## Auto reset network (Android 10+)

Found under **ENGINE → Network & Encryption**:

- **Wait before Airplane Mode ON:** `5, 10, 15, 20, 30, 45 s` (default `10 s`). Cancels immediately if signal returns.
- **Turn Airplane Mode OFF after:** `5, 10, 15, 20, 30, 45 s` (default `5 s`). Retries turning OFF if needed.
- **Safety guards:** ignored while connected to Wi-Fi/Ethernet, if Airplane Mode was turned on manually, or if a single-SIM device reports no SIM; pauses after 4 consecutive failed resets until signal returns (with a 30 s+ cooldown between cycles). Tracks daily reset count and last reset time, with an optional quiet notification.
- **How toggling works on Android 10+:** tries **Root (`su`)** → **Shizuku (`UserService`, silent & works with screen off/locked on Android 11+)** → **Accessibility Settings** (opens **Connection & sharing / Airplane mode** directly when screen is unlocked). Use **Test reset** to verify it on your phone.

## Optional Shizuku Support (Master Toggle)

Under **ENGINE → Shizuku Support (Optional)**, one single toggle controls all optional privileged enhancements. When OFF or when the Shizuku app (`moe.shizuku.privileged.api`) is not installed/running, AdShield operates 100% normally:

- **Auto-applied once when active:** `WRITE_SECURE_SETTINGS` self-grant, battery optimization exemption + `active` standby bucket, and switching conflicting fixed Private DNS (`hostname`) to Automatic (`opportunistic`).
- **Unlocked controls:** silent Auto reset network modes (`Airplane` / `Mobile Data` / `Wi-Fi`), reversible OEM ad system package toggles (`Phone-maker ads`), and a per-app Background Firewall (`RUN_ANY_IN_BACKGROUND`).

## Private-Repo In-App Updater (`UPDATE_TOKEN`)

Store a fine-grained GitHub PAT (`Contents: Read-only`, scoped only to this repo) as repository secret **`UPDATE_TOKEN`** (never hardcoded in source). CI bakes it into `BuildConfig.GITHUB_UPDATE_TOKEN`; for local builds add `UPDATE_TOKEN=...` to gitignored `local.properties`.

- Uses `SmartDns` (system DNS with DoH fallback via `cloudflare-dns.com` / `dns.google`).
- Checks every 12 hours inside `BlocklistSyncWorker` when **Notify on new updates** is ON, and posts a notification once per new release tag.
- Downloads APKs directly via GitHub's Asset API URL, verifies SHA-256 against the CI release notes, and launches the installer via `FileProvider`.

## On-device ML risk scorer

The **On-Device ML & Tracker Detection** toggle runs a two-stage offline pipeline behind user rules, safe allowlists, seeds, and blocklists:

1. **Deterministic heuristics** (`AdHeuristic` / `PhishingHeuristic`)
2. **Offline logistic regression scorer** (`OnDeviceRiskModel.kt`): evaluates entropy, label length, digit ratio, digit-letter alternation, hyphens, subdomain depth, consonant runs, vowel deficit, rare DGA bigrams, TLD priors, tracker/phishing tokens, and URL structure (e.g. `@` authority, obfuscation, cleartext login).

Choose **ML Risk Sensitivity** in **ENGINE**: `Relaxed (88)`, `Balanced (82)`, or `Strict (72)`. To retrain weights locally on your own labeled CSV dataset (`domain_or_url,label`):

```bash
python scripts/train_risk_model.py path/to/dataset.csv
```

## Pop-ups and redirects in browsers (what helps and what doesn't)

- **DNS layer (this app):** the *HaGeZi Pop-Up & Redirect Ads* feed plus built-in pop-under networks stops many pop-up/redirect scripts from loading, so most "download site" pop-ups simply never appear. It cannot stop pop-ups that come from the site's own domain, fake "Download" buttons, or networks not on the list.
- **Browser layer (do this too):** Chrome -> Settings -> Site settings -> *Pop-ups and redirects* = Blocked (and *Intrusive ads* = Blocked). For stronger blocking use **Firefox for Android + uBlock Origin** or **Brave**; a browser extension/engine sees the page itself, which a DNS filter cannot.
- This app deliberately does **not** watch your browser with the accessibility service: that would let it read every page and address you visit.

## Phone-maker ads (MIUI/HyperOS, One UI, ColorOS, Funtouch ...)

DNS blocking covers ads and telemetry that system apps fetch over the internet (built-in seeds for most brands; optional dedicated lists in *Settings -> Phone-maker ads*, off by default). It cannot remove ads drawn by the system UI itself (lock-screen carousels, folder recommendations, notification promos) - switch off "personalized ads / recommendations" in the phone's own settings, or, as a power-user option, disable the ad system package with adb (Xiaomi example: `com.miui.msa.global` - check with `adb shell pm list packages | grep msa`; reversible, not verified on current builds). Warning: the Xiaomi list includes Mi Push and GetApps domains and can break notifications.

## Facebook and Instagram

Ads there are served from the same hosts as normal content, so DNS blocking cannot remove them. The optional skipper (Settings -> *Skip Facebook & Instagram sponsored posts*) scrolls past posts and Reels labelled "Sponsored". It is experimental: Meta's apps hide most view ids, so the defaults match the visible label only and may need updating (use *Selector discovery* + `selectors.json`). It never taps anything, so it cannot open an ad. It cannot remove the ad - you see it for a moment - and it does not handle Stories ads. Meta's terms restrict automation, so treat it as use-at-your-own-risk.

## First-run setup

1. Install the APK (Android 13+: for a sideloaded app open *App info -> three dots -> Allow restricted settings* before enabling accessibility).
2. Open the app, allow notifications, start protection (accept the VPN prompt).
3. Optional - enable the *Ad Skipper* accessibility service.
4. Optional but recommended - one-tap skipper switch / auto re-enable (USB debugging on, run once):
   ```bash
   adb shell pm grant com.kishan.adshield android.permission.WRITE_SECURE_SETTINGS
   ```
   Then add the **Ad Skipper** tile to Quick Settings. Turn it off before banking apps.

Banking apps: add them to the bypass list. They are excluded from the VPN and the skipper steps aside when one opens - but some banks check whether *any* accessibility service is enabled at launch, so the tile (off while banking) is the reliable way.

## Updating the skipper without rebuilding

YouTube changes its UI often (the Shorts/banner ids shipped as defaults are best-effort and unverified). Turn on *Selector discovery*, open the screen, run `adb logcat -s AdShieldDump` to see the current ids, then publish a fixed file. Host a `selectors.json` (see `docs/selectors.example.json`) at an https URL and paste it in *Settings -> Privacy, Pause & Backup*. It is fetched with the blocklist sync and can only change what is matched inside the five media apps.

## Privacy

No analytics, no ads, no accounts, and no background telemetry. The updater only contacts your private GitHub repository (`releases/latest`) using your read-only `UPDATE_TOKEN` when you tap **Check for Updates** or every 12 hours if **Notify on new updates** is enabled. DNS history is stored on-device only (plain SQLite), can be limited to blocked queries, is pruned automatically, and is excluded from Android backups. Uncaught crashes are stored locally in `filesDir/last_crash.txt` (view/copy/clear in **ENGINE → About**). Use *Export* in Settings to move your rules/feeds/settings between phones.

See `CHANGELOG.md` for full release notes and recent changes.
