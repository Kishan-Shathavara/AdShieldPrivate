# Changelog

## Unreleased

### Added
- **Auto reset network** (`AutoResetNetworkCard.kt`, `network/NetworkResetMonitor.kt`, `network/NetworkResetPolicy.kt`, `network/AirplaneModeToggler.kt`):
  - Toggle under **ENGINE → Network & Encryption** that automatically cycles Airplane Mode ON and OFF when mobile network is lost (ignores VPN interface and skips while on Wi-Fi/Ethernet, manual Airplane Mode, or single-SIM `SIM_STATE_ABSENT`).
  - Selectable durations (`5, 10, 15, 20, 30, 45 s`) for both **Wait before Airplane Mode ON** (default `10 s`) and **Turn Airplane Mode OFF after** (default `5 s`).
  - Dual backend for Android 10+: **Root (`su`)** (`cmd connectivity airplane-mode` / API 29 fallback, works with screen off) and **Accessibility Quick Settings** fallback via `YouTubeAdSkipService.toggleAirplaneModeTile()` (with retry & page-2 swipe).
  - Safety & observability: `MAX_CONSECUTIVE_RESETS = 4` retry cap, 30 s+ modem registration cooldown, Airplane Mode OFF retry loop, daily reset counter & last-reset timestamp, optional quiet reset notification, and a **Test reset** button.
  - Wired into `MainActivity`, `BootReceiver`, `AdBlockVpnService`, `YouTubeAdSkipService`, `AdShieldPreferences`, and `SettingsBackup`.
- **On-Device ML Risk Scorer** (`security/OnDeviceRiskModel.kt`, `scripts/train_risk_model.py`):
  - Pure-Kotlin, zero-dependency, 100% offline logistic regression scorer evaluating Shannon entropy, length, digit ratio, digit-letter alternation, hyphens, subdomain depth, consonant runs, vowel deficit, rare DGA bigrams, TLD priors, tracker/phishing tokens, and URL structure.
  - Integrated as Stage 2 in `DomainDecision` (DNS) and Stage 4 in `ThreatClassifier` (URLs, respecting `SAFE_SYSTEM_ALLOWLIST`).
  - Configurable **ML Risk Sensitivity** chips in **ENGINE**: `Relaxed (88)`, `Balanced (82)`, and `Strict (72)` (persisted and included in `SettingsBackup`).
  - Shows `ML Risk: XX/100 • reasons…` on `AI-DETECTED` entries in `LogsTab` as well as in `QuarantineActivity`.
  - Added pure Python 3 stdlib offline trainer (`scripts/train_risk_model.py`) to fit weights from labeled CSV data and output Kotlin constants.
- **One-tap `Restart VPN` banner** in `MainActivity.kt` backed by atomic `AdBlockVpnService.ACTION_RESTART` whenever bypassed apps change while the VPN is running.
- **Private-repo in-app updater** (`util/UpdateChecker.kt`, `util/Http.kt`, `res/xml/file_paths.xml`):
  - Reads build-time `UPDATE_TOKEN` secret into `BuildConfig.GITHUB_UPDATE_TOKEN` (no runtime token input UI, never hardcoded in source).
  - Added `SmartDns` DoH fallback (`cloudflare-dns.com` / `dns.google`) in `Http.feeds` when Android system DNS fails.
  - Added 12-hour update notifications in `BlocklistSyncWorker` (deduped per release tag, opening directly to **ENGINE**).
  - Direct APK download via GitHub Asset API URL (`Accept: application/octet-stream`) with live progress, SHA-256 verification against release notes, `REQUEST_INSTALL_PACKAGES`, and `FileProvider` install launch.
- **Optional Shizuku Support (single master toggle)** (`ShizukuSupportCard.kt`, `shizuku/ShizukuManager.kt`, `shizuku/AirplaneModeUserService.kt`, `aidl/.../IAirplaneModeService.aidl`, `data/OemAdPackages.kt`):
  - Added `dev.rikka.shizuku:api` & `provider` `13.1.5` with R8 keep rules and strictly validated, typed AIDL methods (no arbitrary shell execution).
  - Single **Shizuku Support (Optional)** switch checks installed status (`moe.shizuku.privileged.api`) and automatically falls back to normal mode when OFF/uninstalled/stopped.
  - Auto-applies `WRITE_SECURE_SETTINGS` self-grant, battery optimization exemption + `active` standby bucket, and Private DNS conflict fix once Shizuku becomes `READY`.
  - Unlocks silent Auto reset network modes (`Airplane` / `Mobile Data` / `Wi-Fi`), reversible OEM ad package toggles, and per-app Background Firewall (`BackgroundFirewallDialog`, `RUN_ANY_IN_BACKGROUND`).
- **Architecture & error-handling hardening:**
  - Added `MainViewModel.kt` (`AndroidViewModel`) moving DB mutations, blocklist sync, bypass state, and one-shot Snackbar messages out of `AdShieldApp()`.
  - Added local-only crash logger (`AdShieldApplication.kt` / `CrashLogStore`) saving the latest uncaught stack trace to `filesDir/last_crash.txt` with View / Copy / Clear controls in **ENGINE → About**.
  - Added `BlocklistManager.SyncReport` + `syncAllRemoteHostsDetailed()` and Snackbar feedback for manual host syncs and settings intents.
  - Rethrew `CancellationException` across `BlocklistSyncWorker`, `UpdateChecker`, `MainViewModel`, and `AdBlockVpnService`; replaced silent catches with `Log.w` across core services and Shizuku manager.
  - Added debug-only **LeakCanary `2.14`** (`debugImplementation`) for catching `WebView` / `Context` / `AccessibilityNodeInfo` leaks.
  - Removed `continue-on-error: true` from CI `Lint` step in `.github/workflows/build_apk.yml` so lint errors fail builds.
- **Auto reset network MIUI & detection fixes:**
  - Replaced Control Center / Quick Settings swipes with direct `Settings.ACTION_AIRPLANE_MODE_SETTINGS` (fallback `ACTION_WIRELESS_SETTINGS`) toggling in `YouTubeAdSkipService.kt`, preferring checkable `Switch` nodes over toolbar titles.
  - Fixed `NetworkResetMonitor.kt` to require `NET_CAPABILITY_VALIDATED` (or captive portal) on cellular, added a 5-second periodic poll fallback, and stopped manual **Test reset** runs from burning retry slots or triggering the 30 s cooldown.
- **Unit tests:** added `NetworkResetPolicyTest.kt`, `OnDeviceRiskModelTest.kt`, `UpdateCheckerTest.kt`, `OemAdPackagesTest.kt`, and `ErrorHandlingModelsTest.kt`.

### Changed / Fixed
- **CI / GitHub Actions (`.github/workflows/build_apk.yml`):**
  - Marked `gradlew` executable (`100644 => 100755`) to fix exit code 126 (`Permission denied`) on `ubuntu-latest`.
  - Upgraded actions to Node.js 24 releases (`actions/checkout@v6`, `actions/setup-java@v5`, `actions/upload-artifact@v7`, `actions/download-artifact@v8`).
  - Enabled automatic publishing to **Latest GitHub Releases** (`--latest`, `--clobber` on re-run) on every push to `main`/`master` (and by default on `workflow_dispatch`), complete with version/commit metadata, SHA-256 checksum, direct APK download URL, Android 10+ install instructions, and signing notice.
- **Compose Lint:** fixed `NonObservableLocale` error by replacing `Locale.getDefault()` with `LocalLocale.current.platformLocale` in `AutoResetNetworkCard.kt` and `LogsTab.kt` (verified with `lintRelease`).
- **Lifecycle refreshes:** battery optimization status (`DashboardTab`), `WRITE_SECURE_SETTINGS` self-toggle (`PrivacyToolsCard`), and root/reset stats (`AutoResetNetworkCard`) now refresh on `ON_RESUME`.
- **Performance:** cached `ConnectivityManager` as a lazy field in `AdBlockVpnService` instead of calling `getSystemService()` per DNS packet.
- **Maintainability:** split `MainActivity.kt` (~2,300 lines) into `MainActivity.kt`, `DashboardTab.kt`, `LogsTab.kt`, `RulesTab.kt`, `SettingsTab.kt`, and `Dialogs.kt`.

## 3.4.0 - Comprehensive Ad-Blocking Fixes (YouTube Pre/Mid-Roll, Pop-ups & Center-Screen Ads)
- **YouTube Pre-roll & Mid-roll Ads:**
  - Expanded `Selectors.kt` with modern YouTube skip button IDs (`skip_ad_button_text`, `ad_skip_button_modern`, `modern_skip_ad_button_text`, `skip_ad_renderable`, `ad_skip_view`, `ad_skip_button`, `skip_modern`).
  - Multi-language skip support ("Passer l'annonce", "Omitir anuncio", "Überspringen", "Пропустить", "Pular anúncio", "Atla", "Lewati") with prefix/contains matching for countdown badges.
  - Enhanced ad detection in `isAdPlaying` to identify modern ad countdown formats, ad badges, and multi-language sponsored indicators ("Ad · 1 of 2", "Sponsored", "Ad •", countdown timestamps), preventing pre-roll and mid-roll ads from bypassing auto-mute or skip logic.
  - Upgraded `clickNode` traversal to depth 5 and added direct child button inspection to reliably trigger clicks on nested containers like `ModernSkipAdButton`.
  - Added dedicated YouTube and video ad endpoints to `SEED_DOMAINS` (`ads.google.com`, `ad.youtube.com`, `ads.youtube.com`, `s.youtube.com`, `video-stats.l.google.com`, `stats.g.doubleclick.net`, `pubads.g.doubleclick.net`, `securepubads.g.doubleclick.net`, etc.).
- **Browser Pop-up & Redirect Shield:**
  - Fixed adblock rule parser in `HostsParser.kt`: rules containing option modifiers like `||domain.com$popup`, `||domain.com^$all`, and `||domain.com$third-party` now cleanly extract and validate the domain name, unlocking thousands of previously dropped rules from `popupads.txt`.
  - Added over 30 pervasive mobile pop-up, pop-under, redirect, push-ad, and clickjacking networks to `SEED_DOMAINS` and `AdHeuristic.kt` (`trafficjunky`, `tsyndicate`, `adxad`, `trafficfactory`, `admaven`, `richpush`, `richads`, `rollerads`, `evadav`, `clickadilla`, `galaksion`, `ezmob`, `trafficstars`, `onclickalgo`, `deloplen`, `alwingulla`, `gloaphoo`, `realsrv`, `zeroredirect`, `rtmark`, etc.).
  - Added UI toggle in `PrivacyToolsCard.kt` for "Browser pop-up & redirect shield".
- **Center-Screen & Interstitial Ad Closer:**
  - Added universal interstitial and center-screen ad auto-dismissal to `YouTubeAdSkipService.kt` and `Selectors.kt`.
  - Automatically identifies modal interstitial close buttons (`close_button`, `btn_close`, `dismiss_button`, `interstitial_close`, `com.google.android.gms:id/close_button`, `tt_video_ad_close`, `mbridge_interstitial_close`, etc.) and dismiss symbols ("✕", "X", "×", "Close", "Dismiss", "Skip") in upper/bottom dismiss zones across third-party apps and games.
  - Added `SEED_DOMAINS` coverage for in-app interstitial mediation SDKs (`startappservice.com`, `inner-active.mobi`, `soma.smaato.net`, `pubnative.net`, `ogury.io`, `tapjoy.com`, `kidoz.net`, `casalemedia.com`, `smartyads.com`, `fyber.com`).
  - Added new toggle in `PrivacyToolsCard.kt` ("Auto-dismiss center-screen & interstitial ads") with full export/import support in `SettingsBackup.kt`.
  - Strict security boundaries: system UI (`com.android.systemui`), settings, package installer, input methods, and user-bypassed/banking apps are strictly excluded from accessibility inspection.
- **Auto-Closing Browser Pop-up & Redirect Shield Engine:**
  - Implemented `com.kishan.adshield.browser` subsystem providing end-to-end multi-window pop-up interception and automatic tab closure upon ad detection.
  - `ProtectedWebSettings`: Configures hardened `WebView` settings enforcing `setSupportMultipleWindows(true)`, `javaScriptCanOpenWindowsAutomatically = false`, and HTTPS mixed-content blocks.
  - `TabManager`: Manages provisional background tabs with a 3.5-second ghost tab watchdog timer, preventing hanging `about:blank` pop-ups and enforcing leak-free teardown (`stopLoading()` -> `removeView()` -> `clearHistory()` -> `loadUrl("about:blank")` -> `destroy()`).
  - `ShieldWebChromeClient` & `ShieldWebViewClient`: Intercepts `onCreateWindow` transport messages, tracks multi-hop redirect chains, and immediately calls `closeTab()` if a newly opened tab targets an ad network. Halts same-window redirect hijacking without disrupting active browsing. Sinkholes secondary ad/tracker subresources in `shouldInterceptRequest`.
  - Added interactive `WebShieldActivity` browser sandbox and pop-up tester with real-time animated HUD pill notifications when ads are auto-closed.
- **System-Wide Link Guardian & Phishing Shield:**
  - Implemented `com.kishan.adshield.security` package featuring `LinkGuardianActivity`: a system-wide Intent proxy capturing external `http`/`https` VIEW intents across all Android applications (SMS, WhatsApp, Telegram, email, social feeds).
  - `PhishingHeuristic`: Engine for detecting IDN homograph spoofing (Punycode `xn--` mixed Cyrillic/Greek lookalike glyphs), brand typosquatting via Levenshtein distance against 16 protected high-value targets (`paypal`, `google`, `apple`, `binance`, `chase`, `wellsfargo`, etc.), raw IP credential endpoints, and high-abuse TLDs combined with sensitive auth tokens.
  - `ThreatClassifier`: Staged multi-tier evaluation pipeline orchestrating LRU cached verdicts, local threat blocklists (`BlocklistManager`), and zero-telemetry heuristics.
  - `QuarantineActivity`: High-impact warning screen alerting the user with threat taxonomy, risk score gauge, safe `"Return to Safety"` abort action, an isolated sandbox launch button, and a 3-second countdown gated bypass.
  - `SecurityNotifier`: High-priority Android notification channel (`CHANNEL_THREATS`) with instant alerts and audit logging to Room database (`dns_logs`).
  - Added preference toggle (`KEY_LINK_GUARDIAN_ENABLED`) and Default Link Interceptor role setup button in `PrivacyToolsCard.kt`.
- **QA / Test Suite:**
  - Added `PhishingThreatDetectionTest.kt` with unit tests for IDN homograph spoofing, Levenshtein typosquatting, brand impersonation, raw IP auth endpoints, high-risk TLDs, and legitimate brand immunity.
  - Added `RedirectShieldLogicTest.kt` with unit tests for known pop-up networks, dynamic heuristic redirect patterns, multi-hop redirect chains, and subresource vs main-frame tab action discrimination.
  - Added `SelectorsTest.kt` with unit tests for modern selectors, flag evaluation, JSON remote selector parsing, and system package exclusion.
  - Updated `DomainDecisionTest.kt` and `ListLogicTest.kt` to cover adblock `$popup` parsing, new seed precedence, and updated heuristic regex.
  - Total test suite expanded to 44 release unit tests (100% passing).

## 3.3.1 - QA / QC pass
- **Stability:** background coroutines (VPN, accessibility, blocklist) now have an exception handler, so an unexpected error is logged instead of crashing the app; blocklist init and DNS forwarding are guarded.
- **Blocking logic:** your own rules now always override built-in lists (a block on `youtube.com` was being overridden by built-in `m.youtube.com` / `www.youtube.com` entries). Logic extracted into a pure, unit-tested `DomainDecision` (13 precedence tests).
- **Build safety:** Material3 opt-in added to `PrivacyToolsCard.kt` (possible compile error with `FilterChip`).
- **UI:** selected tab survives process death; dark-mode / font / language changes no longer recreate the activity.
- **Security hardening:** remote `selectors.json` lists capped at 50 entries and skip labels must contain "skip".
- **Performance:** accessibility event handling reduced to 500 nodes / 400 ms (needs on-device profiling).
- **Tests:** 29 unit tests (DNS, parsing, lists, heuristic, decision precedence, limiter, brand detection). See `AdShield_QA_QC_TestCases.xlsx` for the full matrix and what still needs a device.

## 3.3.0 - phone-maker ads & telemetry
- New **Settings -> Phone-maker ads** card: detects your brand and offers the matching optional feed (HaGeZi native lists for Xiaomi/Redmi/POCO, Samsung, Oppo/realme/OnePlus, vivo/iQOO, Huawei). All URLs verified to download and parse. **Off until you switch it on**; switching on downloads it immediately, switching off keeps the file for quick re-enable.
- The Xiaomi list carries a visible warning: it includes Mi Push and Mi app-store (GetApps) domains, so notifications/GetApps can break.
- Brands without a dedicated list (Honor, Tecno/Infinix/itel, Motorola, Asus, Nothing, Lava, Micromax, Nokia, ZTE/RedMagic) are told so; stock Pixel/Android has no maker ad system.
- Unit tests for brand detection (16 tests total).

## 3.2.0 - pop-ups/redirects and Facebook/Instagram
- **Pop-up & redirect protection (DNS level):** new default feed *HaGeZi Pop-Up & Redirect Ads* (~48k domains; verified to parse), added once to existing installs (delete it and it stays deleted). Pop-under networks (PopAds, PopCash, ExoClick, Adsterra, Monetag, HilltopAds, ClickAdu, Adcash, JuicyAds, PropellerAds) added to the built-in list and heuristic.
- **Facebook / Instagram (opt-in, experimental):** scrolls past a post/Reel with a visible "Sponsored" label using the accessibility *scroll* action only (no taps, no gestures). Off by default; turning it on adds the Facebook, Facebook Lite and Instagram apps to the accessibility scope. Stories ads not handled. Selector discovery for these apps prints only view ids and "Sponsored" labels (never on-screen messages).
- Fixed two compile-order slips caught by the compile check before release.

## 3.1.1
- The manual **Sync** button now also downloads the optional `selectors.json` (before, only the 12-hour background sync did).

## 3.1.0 - more YouTube ad formats
- **Shorts ads:** when the Shorts player is on screen and a *visible* "Sponsored" marker is present, the app swipes to the next Short. Rate-limited (min 1.5 s apart, max 4 per 12 s and 8 per minute) so a misdetection can never loop.
- **Companion banners / shopping cards:** closes them when a dismiss control with an ad-specific id/label is visible.
- **Selector discovery:** optional switch that logs visible YouTube view ids to logcat (`adb logcat -s AdShieldDump`), plus new `selectors.json` keys (`shortsContainerIds`, `shortsAdIds`, `shortsAdTexts`, `companionCloseIds`, `companionCloseTexts`) so UI changes can be fixed without a rebuild.
- Both features have on/off toggles (Settings -> Privacy, Pause & Backup -> YouTube extras) and are included in settings export/import.
- Not handled (by design): in-feed "Sponsored" cards and the home masthead; non-skippable / bumper ads can only be muted or waited out.

## 3.0.0 - audit fixes & hardening

### Build / CI
- **Stable signing key.** CI no longer generates a new key every run (which made updates impossible to
  install over the previous build). Key + passwords come from GitHub Secrets; without them the build still
  works but warns that it is using a throwaway key. Passwords are no longer hardcoded anywhere.
- `versionCode` now derives from the CI run number, so each build installs as an update.
- R8 + resource shrinking enabled (the APK was ~40 MB). `*.keystore` / `*.jks` added to `.gitignore`.
- Workflow runs with read-only permissions; the optional GitHub Release step lives in its own job.
- Lint and unit tests run in CI (non-blocking). Unit tests added for the DNS parser/cache, list parser and heuristic.

### VPN / DNS
- **TUN fd is now blocking** (`setBlocking(true)`) - the loop could busy-spin a CPU core before.
- **No more "ON but dead" state**: a null `establish()` or a dying read loop now stops the service cleanly; `onRevoke()` handled.
- **IPv6 DNS is really intercepted** (it was silently dropped) incl. mandatory UDP checksum.
- **DNS cache honors real TTLs** and never caches SERVFAIL/NXDOMAIN/empty/truncated answers; cached answers are served with reduced TTLs.
- Upstream failure returns SERVFAIL immediately instead of making apps wait for a timeout; load is bounded (16 worker threads, 256 pending).
- DoH now uses OkHttp (HTTP/2, pooled connections) with built-in bootstrap IPs for the known providers.
- **Strict DoH** option (no plaintext fallback). **Custom DNS** now works with DoH on (IP *or* https:// URL) and is validated.
- App-name lookup is cached per UID; DB writes are batched; foreground service stays foreground (minimized notification) when the notification is "off".
- New: pause blocking for 15 min (notification action / Settings), `setMetered(false)`, configure intent.
- Parser hardened: bounds-checked, ignores fragments, rejects compression pointers in questions, signed-byte bug fixed (fuzz-tested).

### Blocklists
- **Heuristic rewritten**: whole-label matches only. Previously it blocked `static.*` CDNs, `adobe.com`,
  `addons.mozilla.org`, `admin.wordpress.com`, parcel-tracking sites, etc. and saved those blocks forever.
- **Lists can shrink again**: one cleaned file per source, rebuilt from enabled sources + your rules.
  Deleting a source, a rule, or clearing auto-detected rules takes effect immediately and permanently.
- Memory-compact domain set (8 bytes/domain) - large feeds can no longer OOM the app; 3M domain cap, 120 MB download cap.
- Parser accepts tab-separated hosts, adblock `||domain^` lines; validates every domain; HTTPS-only feeds; HTTP status checked; atomic file replace.
- Allowlist is evaluated before blocklists at every level (a bad feed entry can't break FCM/connectivity checks).
- Removed over-blocking seeds: `analytics.google.com`, `*.samsungdm.com`, `resolver.msg.xiaomi.net`.

### Accessibility skipper
- Scoped to the 5 media apps (XML `packageNames`, refreshed at runtime to also see bypassed apps); removed unneeded event types.
- `canPerformGestures` added (tap/swipe fallbacks never worked without it).
- One tree walk per throttled event instead of dozens; recycled nodes on Android 10-12.
- Mute uses ADJUST_MUTE/UNMUTE + 6 s watchdog: leaving the app mid-ad no longer leaves the phone silent; "Sponsored" feed labels no longer trigger it.
- Removed risky click targets (`ad_progress_text`, generic "Close"/"Dismiss" during playback); ancestor click depth limited to 2; plain "Skip" text only acted on while an ad is detected.
- Selectors are data (`Selectors.kt`) and can be updated via an optional remote `selectors.json` (cannot widen the app list).
- New one-tap **Ad Skipper** Quick Settings tile + notification re-enable via `WRITE_SECURE_SETTINGS` (one-time adb grant).

### Data / privacy / UI
- `allowBackup=false` (the DNS history DB was being backed up). Settings export/import added instead.
- Log retention (1/7/30 days), 20k row cap, optional "don't log allowed queries", indices + proper Room migration 3→4 (no more destructive wipe).
- Room singleton race fixed; UI flows are lifecycle-aware (no background re-querying); accessibility skips no longer inflate "blocked domains".
- `POST_NOTIFICATIONS` is now requested on Android 13+. Warning banner when Private DNS (strict) bypasses the filter.
- Boot receiver no longer exported / no LOCKED_BOOT handling; restores a running VPN after app updates.
