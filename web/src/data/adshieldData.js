export const APP_META = {
  name: 'AdShield Private',
  version: 'v3.4.0',
  minAndroid: 'Android 10+',
  repoUrl: 'https://github.com/Kishan-Shathavara/AdShieldPrivate',
  releasesUrl: 'https://github.com/Kishan-Shathavara/AdShieldPrivate/releases/latest',
  changelogUrl: 'https://github.com/Kishan-Shathavara/AdShieldPrivate/blob/main/CHANGELOG.md',
  webShieldGuideUrl: 'https://github.com/Kishan-Shathavara/AdShieldPrivate/blob/main/docs/web_shield_guide.md',
};

export const SENSITIVITY_LEVELS = [
  { id: 'relaxed', label: 'Relaxed', threshold: 88, note: 'Fewest false positives — only high-confidence threats.' },
  { id: 'balanced', label: 'Balanced', threshold: 82, note: 'Recommended everyday setting for ads & DGA domains.' },
  { id: 'strict', label: 'Strict', threshold: 72, note: 'Aggressive scoring for unknown trackers & phishing hosts.' },
];

export const SIMULATOR_DOMAINS = [
  {
    domain: 'ads.youtube.com',
    category: 'Video Ad Endpoint',
    baseScore: 98,
    stage: 'Seed & Blocklist',
    verdict: 'blocked',
    reason: 'Matched built-in SEED_DOMAINS YouTube ad telemetry host.',
  },
  {
    domain: 'popads.net',
    category: 'Pop-under Network',
    baseScore: 96,
    stage: 'HaGeZi Pop-Up Feed',
    verdict: 'blocked',
    reason: 'Known mobile pop-under / redirect network stopped via NXDOMAIN.',
  },
  {
    domain: 'paypal-verify-login.top',
    category: 'Phishing / Typosquat',
    baseScore: 91,
    stage: 'Link Guardian + ML',
    verdict: 'quarantine',
    reason: 'Brand impersonation + high-abuse TLD + auth token heuristic.',
  },
  {
    domain: 'x7k9q2z8m1.xyz',
    category: 'Unknown DGA Host',
    baseScore: 78,
    stage: 'OnDeviceRiskModel',
    verdict: 'ml',
    reason: 'High Shannon entropy, digit-letter alternation, rare bigrams.',
  },
  {
    domain: 'api.phonepe.com',
    category: 'Bypassed Banking App',
    baseScore: 6,
    stage: 'VPN Bypass List',
    verdict: 'bypassed',
    reason: 'Excluded from local VPN tunnel so UPI payments go direct.',
  },
  {
    domain: 'wikipedia.org',
    category: 'Regular Traffic',
    baseScore: 4,
    stage: 'DoH HTTP/2 Forward',
    verdict: 'allowed',
    reason: 'Clean domain forwarded securely over DNS-over-HTTPS.',
  },
];

export const CORE_FEATURES = [
  {
    id: 'dns-vpn',
    tag: 'Layer 01',
    title: 'Local DNS Sinkhole VPN',
    summary: 'Captures DNS only (IPv4 + IPv6) on-device. Blocked domains get NXDOMAIN; clean queries forward over HTTP/2 DoH.',
    highlights: [
      'No remote proxy server — traffic stays on your phone',
      'Optional strict DoH mode via Cloudflare / Google DNS',
      'User allow/block rules always override built-in lists',
      '12-hour WorkManager sync + manual Sync button',
    ],
    badge: 'Zero proxy',
    accent: 'lime',
    span: 'lg:col-span-2',
  },
  {
    id: 'ml-risk',
    tag: 'Layer 02',
    title: 'On-Device ML Risk Scorer',
    summary: '100% offline logistic regression model layered behind blocklists to catch brand-new DGA, tracker, and phishing hosts.',
    highlights: [
      'Evaluates Shannon entropy, digit ratios, consonant runs & bigrams',
      'Tunable Relaxed (88) / Balanced (82) / Strict (72) thresholds',
      'Explains every AI-DETECTED flag with human-readable reasons',
      'Includes Python trainer script for custom CSV datasets',
    ],
    badge: '100% offline',
    accent: 'glacier',
    span: 'lg:col-span-1',
  },
  {
    id: 'ad-skipper',
    tag: 'Layer 03',
    title: 'Media Ad Skipper',
    summary: 'Scoped accessibility helper for YouTube, YouTube Music, Spotify, Twitch, and SoundCloud — skips, swipes Shorts, and mutes.',
    highlights: [
      'Multi-language skip matching (EN, FR, ES, DE, RU, PT, TR, ID)',
      'Rate-limited Shorts ad swiping & companion banner closing',
      'Triggers YouTube My Ad Center block flow & auto-mutes unskippables',
      'Remote selectors.json support to adapt without rebuilding',
    ],
    badge: '5 media apps',
    accent: 'lime',
    span: 'lg:col-span-1',
  },
  {
    id: 'link-guardian',
    tag: 'Layer 04',
    title: 'Link Guardian & Phishing Shield',
    summary: 'System-wide http/https link interceptor that inspects links from SMS, WhatsApp, email, and social apps before they open.',
    highlights: [
      'Detects IDN homograph spoofing (Punycode lookalike glyphs)',
      'Levenshtein typosquatting checks for 16 high-value brands',
      'Quarantine screen with risk gauge & 3-second safety gate',
      'Logs every blocked threat locally to Room SQLite',
    ],
    badge: 'Anti-phishing',
    accent: 'amber',
    span: 'lg:col-span-1',
  },
  {
    id: 'auto-reset',
    tag: 'Layer 05',
    title: 'Auto Reset Network',
    summary: 'Detects dead or stuck mobile data (checks NET_CAPABILITY_VALIDATED) and cycles Airplane Mode automatically when Wi-Fi is off.',
    highlights: [
      '5s periodic poll fallback catches silent tower drops',
      'Configurable 5 / 10 / 15 / 20 / 30 / 45 s wait & restore delays',
      'Root → Shizuku (screen-off silent) → Settings fallback',
      'Ignores Wi-Fi, manual Airplane Mode, and empty SIM slots',
    ],
    badge: 'Android 10+',
    accent: 'glacier',
    span: 'lg:col-span-1',
  },
  {
    id: 'web-shield',
    tag: 'Layer 06',
    title: 'Web Shield Pop-up Sandbox',
    summary: 'Isolated hardened WebView sandbox that intercepts multi-window pop-ups, tracks redirect chains, and auto-closes ghost tabs.',
    highlights: [
      'Blocks javascriptCanOpenWindowsAutomatically & mixed content',
      '3.5-second ghost tab watchdog prevents blank-tab lockups',
      'Live animated HUD pill confirms every auto-closed ad tab',
      'Clean teardown stops loading and destroys WebView safely',
    ],
    badge: 'Sandbox',
    accent: 'amber',
    span: 'lg:col-span-2',
  },
];

export const SHIZUKU_AUTO_FIXES = [
  {
    title: 'WRITE_SECURE_SETTINGS self-grant',
    detail: 'Unlocks the one-tap Ad Skipper Quick Settings tile with no PC ADB command.',
  },
  {
    title: 'Battery exemption + active standby bucket',
    detail: 'Prevents aggressive OEM killers (MIUI / HyperOS / One UI) from stopping AdShield.',
  },
  {
    title: 'Private DNS conflict fix',
    detail: 'Switches fixed custom hostname mode to Automatic (opportunistic) so DNS blocking works.',
  },
];

export const SHIZUKU_UNLOCKED_CONTROLS = [
  {
    title: 'Silent Auto Reset Network modes',
    detail: 'Choose Airplane Mode, Mobile Data, or Wi-Fi cycling — works even with screen off or locked.',
  },
  {
    title: 'OEM ad system package toggles',
    detail: 'Safely disable and re-enable installed phone-maker ad packages from inside the app.',
  },
  {
    title: 'Per-app Background Firewall',
    detail: 'Restrict chatty background apps using RUN_ANY_IN_BACKGROUND app-ops controls.',
  },
];

export const BANKING_GROUPS = [
  {
    group: 'UPI & Wallets',
    apps: ['CRED', 'PhonePe', 'Google Pay', 'Paytm', 'BHIM', 'Amazon Pay', 'Navi', 'slice', 'Jupiter', 'Fi Money', 'MobiKwik', 'Freecharge'],
  },
  {
    group: 'Major Banks',
    apps: ['ICICI iMobile Pay', 'YONO SBI', 'HDFC MobileBanking', 'PayZapp', 'Axis Mobile', 'Kotak811', 'PNB One', 'bob World', 'IDFC FIRST', 'Canara ai1', 'Vyom', 'IndusMobile'],
  },
  {
    group: 'Brokers & Gov',
    apps: ['Groww', 'Zerodha Kite', 'Angel One', 'DigiLocker', 'UMANG', 'mParivahan', 'PayPal'],
  },
];

export const OEM_BRANDS = [
  {
    id: 'xiaomi',
    name: 'Xiaomi / Redmi / POCO',
    list: 'HaGeZi Native Xiaomi',
    status: 'Optional list available',
    note: 'Covers MIUI / HyperOS ad & telemetry endpoints. Also disable personalized recommendations in system settings.',
    warning: 'Includes Mi Push and GetApps domains — enabling this list can delay notifications or break GetApps.',
    adb: 'adb shell pm list packages | grep msa',
  },
  {
    id: 'samsung',
    name: 'Samsung (One UI)',
    list: 'HaGeZi Native Samsung',
    status: 'Optional list available',
    note: 'Stops Samsung native telemetry and promo ad fetches while leaving core OS services intact.',
    warning: 'Off by default so users opt in intentionally.',
    adb: null,
  },
  {
    id: 'oppo',
    name: 'Oppo / realme / OnePlus',
    list: 'HaGeZi Native Oppo/realme',
    status: 'Optional list available',
    note: 'Targets ColorOS / realme UI / OxygenOS background analytics and store promotion domains.',
    warning: 'Check app store or theme services if you rely on them regularly.',
    adb: null,
  },
  {
    id: 'vivo',
    name: 'vivo / iQOO',
    list: 'HaGeZi Native vivo',
    status: 'Optional list available',
    note: 'Blocks Funtouch OS / OriginOS telemetry and system recommendation fetches.',
    warning: 'Off by default — enable in ENGINE → Phone-maker ads.',
    adb: null,
  },
  {
    id: 'huawei',
    name: 'Huawei',
    list: 'HaGeZi Native Huawei',
    status: 'Optional list available',
    note: 'Filters Huawei native tracker & ad delivery domains.',
    warning: 'May affect AppGallery promo banners or Huawei Cloud metrics.',
    adb: null,
  },
  {
    id: 'pixel',
    name: 'Pixel / Stock Android',
    list: 'No OEM ad system',
    status: 'Clean by default',
    note: 'Stock Android and Pixel devices do not ship a phone-maker ad system list; standard DNS feeds cover everything.',
    warning: null,
    adb: null,
  },
];

export const SETUP_STEPS = [
  {
    step: '01',
    title: 'Install & Allow Restricted Settings',
    description:
      'Download the latest signed APK from GitHub Releases (or via the in-app updater). On Android 13+, sideloaded apps need restricted settings enabled once before turning on Accessibility.',
    tip: 'App info → three dots (⋮) → Allow restricted settings',
    command: null,
  },
  {
    step: '02',
    title: 'Start the Local DNS Firewall',
    description:
      'Open AdShield Private, allow notifications, and tap ENGAGE ADSHIELD FIREWALL. Accept the local VPN prompt — DNS queries stay on-device and exit over HTTP/2 DoH.',
    tip: 'Keep Android Private DNS set to Off or Automatic (not custom hostname).',
    command: null,
  },
  {
    step: '03',
    title: 'Enable Ad Skipper & Quick Settings Tile',
    description:
      'Optionally turn on the Ad Skipper accessibility service (scoped strictly to the 5 media apps). Grant WRITE_SECURE_SETTINGS once via ADB or the Shizuku master toggle for a one-tap tile.',
    tip: 'Flip the Ad Skipper tile OFF whenever using strict banking/UPI apps.',
    command: 'adb shell pm grant com.kishan.adshield android.permission.WRITE_SECURE_SETTINGS',
  },
  {
    step: '04',
    title: 'Pair with a Hardened Browser',
    description:
      'For in-page pop-ups and fake download buttons that share the site’s own domain, pair AdShield with Chrome site settings or Firefox for Android + uBlock Origin (or Brave).',
    tip: 'Chrome → Settings → Site settings → Pop-ups and redirects = Blocked',
    command: null,
  },
];

export const HONEST_LIMITS = [
  {
    title: 'In-stream video ads',
    body: 'DNS blocking cannot remove ads served from the same domain as the video itself — that is why the optional Ad Skipper exists.',
  },
  {
    title: 'Private DNS hostname conflicts',
    body: 'Android’s Private DNS set to a custom hostname bypasses local VPN DNS filtering. AdShield warns you (and Shizuku can auto-fix it).',
  },
  {
    title: 'Hardcoded DoH apps',
    body: 'A few apps bypass Android’s system DNS with their own hardcoded DoH servers. No local DNS-only VPN can intercept those.',
  },
  {
    title: 'Browser privacy boundary',
    body: 'AdShield deliberately does not read browser screens via Accessibility, keeping your browsing addresses and page contents completely private.',
  },
];

export const FAQ_ITEMS = [
  {
    q: 'Does AdShield Private collect any data or show ads?',
    a: 'No. Zero analytics, zero accounts, zero telemetry, and zero ads. DNS logs stay strictly in local SQLite on your device (excluded from Android backups), and crash traces are saved locally in filesDir/last_crash.txt.',
  },
  {
    q: 'Do I need root or Shizuku to use it?',
    a: 'Neither. Root is never required, and Shizuku is 100% optional behind a single master toggle under ENGINE → Shizuku Support. When OFF or uninstalled, AdShield operates completely normally.',
  },
  {
    q: 'Will banking and UPI apps like CRED, PhonePe, or Google Pay work?',
    a: 'Use the one-tap Banking & UPI Bypass preset in Bypassed Apps, then tap Restart VPN. If a bank flags any active Accessibility service at launch, switch off the Ad Skipper Quick Settings tile while banking.',
  },
  {
    q: 'How does Shizuku behave when Wi-Fi disconnects?',
    a: 'Wi-Fi is only needed to start Shizuku via Wireless debugging. Once running, Shizuku stays alive on mobile data until a reboot (disable Battery Saver restrictions on Shizuku on MIUI/HyperOS).',
  },
  {
    q: 'How does the in-app updater work?',
    a: 'It checks public GitHub Releases directly with zero auth tokens baked into the APK, checks every 12 hours when enabled, verifies SHA-256 against the release notes, and installs via FileProvider.',
  },
];
