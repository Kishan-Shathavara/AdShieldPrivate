<p align="center">
  <img src="docs/assets/playstore_icon.jpg" width="128" height="128" alt="AdShield Private Logo" />
</p>

# AdShield Private

A personal, no-telemetry Android ad blocker:

- **DNS sinkhole VPN** - a local VPN that only captures DNS (IPv4 + IPv6). Blocked names get NXDOMAIN; everything else goes out over DNS-over-HTTPS (HTTP/2) with an optional strict mode.
- **Ad skipper** (accessibility service) for YouTube, YouTube Music, Spotify, Twitch and SoundCloud: skips skippable ads, swipes past Shorts ads, closes companion banners, runs YouTube's *My Ad Center* block flow, auto-mutes unskippable ads.
- Pop-up / redirect protection via DNS feeds; optional (experimental) Facebook/Instagram sponsored-post skipper.
- Compose UI, Room, WorkManager (12-hour list sync), Quick Settings tiles, boot auto-start.

> Honest limits: DNS blocking can't remove in-stream video ads served from the same hosts as the video (that's what the skipper is for), apps with their own hardcoded DNS/DoH bypass it, and Android's *Private DNS -> custom hostname* mode bypasses it (the app warns you). Permissions held: VPN, accessibility (content access, scoped to the 5 media apps), `QUERY_ALL_PACKAGES` (bypass picker), notifications, boot.

## Build (GitHub Actions)

1. Push to GitHub (keep the repo **private**).
2. One-time: create a signing key and store it as repository secrets - this is what lets every new build install *over* the old one without losing settings:
   ```bash
   keytool -genkeypair -v -keystore adshield.jks -alias adshield_key -keyalg RSA -keysize 2048 -validity 10000
   base64 -w0 adshield.jks        # copy output -> secret KEYSTORE_B64
   # secrets KS_PASS and KEY_PASS = the passwords you chose. Never commit the .jks.
   ```
3. Every push builds a signed APK (Actions -> run -> Artifacts). Run the workflow manually with *publish_release* to also create a GitHub Release (handy with the Obtainium app for one-tap updates).

Local build: JDK 21 + Gradle 9.9.4 -> `./gradlew assembleRelease` (signed with the debug key unless `app/release.keystore`, `KS_PASS`, `KEY_PASS` are set). Unit tests: `./gradlew testReleaseUnitTest`.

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

No analytics, no ads, no accounts. DNS history is stored on-device only (plain SQLite), can be limited to blocked queries, is pruned automatically, and is excluded from Android backups. Use *Export* in Settings to move your rules/feeds/settings between phones.

See `CHANGELOG.md` for everything that changed in 3.0.0.
