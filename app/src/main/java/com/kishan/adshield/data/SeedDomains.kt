package com.kishan.adshield.data

/**
 * Built-in seed list of mobile ad networks, telemetry and OEM trackers.
 *
 * Deliberately NOT included (they break real features): analytics.google.com (the Google
 * Analytics dashboard), *.samsungdm.com (Samsung device management / updates) and
 * resolver.msg.xiaomi.net (Mi Push resolver). Add them yourself via a custom rule if you want.
 */
internal val SEED_DOMAINS: List<String> = listOf(
        // Google & DoubleClick
        "googleads.g.doubleclick.net", "pagead2.googlesyndication.com", "adservice.google.com",
        "tpc.googlesyndication.com", "app-measurement.com", 
        "ad.doubleclick.net", "static.doubleclick.net", "m.doubleclick.net",
        "mediavisor.doubleclick.net", "adclick.g.doubleclick.net", "admob.com", "media.admob.com",
        // Facebook / Meta Audience Network
        "ads.facebook.com", "an.facebook.com", "pixel.facebook.com",
        // Twitter / X & LinkedIn
        "ads-api.twitter.com", "advertising.twitter.com", "ads.linkedin.com",
        // TikTok / ByteDance / Pangle
        "ads.tiktok.com", "analytics.tiktok.com", "log.byteoversea.com", "toblog.ctobsnssdk.com",
        "pangle-ads.com", "ads.pangle.io", "api-access.pangolin-sdk-toutiao.com",
        // Unity Ads
        "unityads.unity3d.com", "adserver.unityads.unity3d.com", "auction.unityads.unity3d.com",
        "config.unityads.unity3d.com", "webview.unityads.unity3d.com", "events.mz.unity3d.com",
        // AppLovin & MoPub
        "applovin.com", "rt.applovin.com", "d.applovin.com", "a.applovin.com", "ms.applovin.com",
        "ads.mopub.com", "ads.mp.mydas.mobi",
        // InMobi
        "ads.inmobi.com", "config.inmobi.com", "telemetry.inmobi.com",
        // Vungle / Liftoff
        "ads.vungle.com", "api.vungle.com", "events.liftoff.io",
        // ironSource & Supersonic
        "supersonicads-a.akamaihd.net", "init.supersonicads.com", "outcome-ssp.supersonicads.com",
        // Mintegral
        "setting.mintegral.net", "analytics.mintegral.net",
        // Chartboost
        "ads.chartboost.com", "live.chartboost.com", "da.chartboost.com",
        // AdColony
        "adc3-launch.adcolony.com", "events3alt.adcolony.com", "wd.adcolony.com",
        // Amazon Ads
        "amazon-adsystem.com", "aax-us-east.amazon-adsystem.com", "c.amazon-adsystem.com", "s.amazon-adsystem.com",
        // Ad Exchanges & Native
        "outbrain.com", "widgets.outbrain.com", "taboola.com", "trc.taboola.com",
        "criteo.com", "dis.criteo.com", "gum.criteo.com", "bidswitch.net",
        "rubiconproject.com", "fastlane.rubiconproject.com", "openx.net",
        "pubmatic.com", "ads.pubmatic.com", "adnxs.com", "ib.adnxs.com",
        "smartadserver.com", "ads.yahoo.com", "analytics.yahoo.com", "gemini.yahoo.com",
        "scorecardresearch.com", "sb.scorecardresearch.com", "b.scorecardresearch.com",
        // Telemetry & Tracking SDKs
        "flurry.com", "data.flurry.com", "branch.io", "api.branch.io", "api2.branch.io",
        "adjust.com", "app.adjust.com", "appsflyer.com", "t.appsflyer.com", "events.appsflyer.com",
        "mixpanel.com", "api.mixpanel.com", "decide.mixpanel.com",
        "amplitude.com", "api.amplitude.com", "segment.io", "api.segment.io",
        "braze.com", "sdk.iad-01.braze.com", "onesignal.com", "clevertap.com", "moengage.com",
        "e.crashlytics.com", "settings.crashlytics.com", "crashlyticsreports-pa.googleapis.com",
        "ingest.sentry.io",
        // Spotify In-App Ad, Telemetry & Tracking Endpoints
        "ads-fa.spotify.com", "audio-fa.scdn.co", "video-fa.scdn.co",
        "adeventtracker.spotify.com", "analytics.spotify.com", "log.spotify.com",
        "crashdump.spotify.com", "omgm.spotify.com", "audio-fa.spotify.com",
        "adstudio.spotify.com", "heads4-ak.spotify.com.edgesuite.net",
        // ════════════════════════════════════════════════════════════════
        // OEM CUSTOM OS AD & TELEMETRY DOMAINS
        // Covers system-level ads injected by pre-installed OEM apps that
        // bypass standard ad-network blocklists entirely.
        // ════════════════════════════════════════════════════════════════
        // ── MIUI / HyperOS (Xiaomi · Redmi · POCO) ──────────────────────
        // GetApps store ads, Mi Browser ads, Mi Video ads, MIUI system ad SDK
        "ad.xiaomi.com", "ads.xiaomi.com", "api.ad.xiaomi.com",
        "sdkconfig.ad.xiaomi.com", "sdkapp.uve.weibo.com",
        "ad.intl.xiaomi.com", "api.ad.intl.xiaomi.com", "sdkconfig.ad.intl.xiaomi.com",
        "globalapi.ad.xiaomi.com", "tracking.miui.com", "tracking.intl.miui.com",
        "data.mistat.xiaomi.com", "mistat.xiaomi.com", "mistat.intl.xiaomi.com",
        // MIUI ad resolver
        "specials.m.mi.com",        // Mi special offers / promo ads
        "ad.market.xiaomi.com",     // GetApps in-store ads
        "adservice.global.xiaomi.com",
        // ── One UI (Samsung) ─────────────────────────────────────────────
        // Galaxy Store ads, Samsung Internet sponsored content, Samsung TV ads
        "samsungads.com", "adins.samsung.com", "ads.samsung.com",
        "adservice.samsung.com", "samsungacr.com",
        "analytics.samsung.com", 
        "global.adsafeprotected.com", // Samsung Internet ad verification
        "gtm.samsung.com",            // Samsung tag manager (ad pixels)
        "launchmetrics.sec.samsung.com",
        "samsungcloud.com.edgekey.net", // Samsung CDN for sponsored banners
        // Samsung DM ad scheduler
        // ── OxygenOS / ColorOS (OnePlus · OPPO · Realme) ─────────────────
        // Merged OPPO/OnePlus ad stack after BBK acquisition
        "ad.coloros.com", "ads.coloros.com", "adservice.coloros.com",
        "stat.coloros.com", "tracking.coloros.com",
        "ads.oppo.com", "adservice.oppo.com", "tracking.oppo.com",
        "stat.oppo.com", "log.oppo.com",
        "ad.heytap.com", "ads.heytap.com",   // HeyTap (OPPO cloud ad SDK)
        "datastat.heytap.com", "stat.heytap.com",
        "adsfs.oppomobile.com",               // OPPO mobile ad file server
        "log.nearme.com.cn",                  // ColorOS analytics
        // ── Realme UI (Realme) ────────────────────────────────────────────
        "ads.realme.com", "adservice.realme.com",
        "log.realme.com", "stat.realme.com", "tracking.realme.com",
        "ad.realmemobile.com", "push.realme.com",
        // ── Funtouch OS / OriginOS (Vivo) ────────────────────────────────
        "ads.vivo.com.cn", "api.ad.vivo.com.cn", "sdkconfig.ad.vivo.com",
        "ad.vivo.com", "ads.vivoglobal.com",
        "tracking.vivo.com.cn", "stat.vivo.com.cn",
        "log.vivo.com.cn", "adservice.vivo.com.cn",
        "intad.vivo.com.cn",                   // Vivo international ad endpoint
        "vivoad.vivoglobal.com",
        // ── Hello UI / Moto My UX (Motorola · Lenovo) ────────────────────
        "ads.motorola.com", "adservice.motorola.com",
        "moto-adservice.motorola.com", "analytics.motorola.com",
        "tracking.motorola.com", "log.motorola.com",
        "ads.lenovo.com", "adservice.lenovo.com", "analytics.lenovo.com",
        // ── MagicOS (Honor) ───────────────────────────────────────────────
        "ad.hihonor.com", "ads.hihonor.com", "adservice.hihonor.com",
        "analytics.hihonor.com", "stat.hihonor.com", "log.hihonor.com",
        "appadver.hihonor.com",
        // ── EMUI (Huawei) ─────────────────────────────────────────────────
        // AppGallery banner ads, Petal Search sponsored, HMS ad SDK
        "ad.hicloud.com", "adservice.hicloud.com",
        "adservice.cloud.huawei.com", "hwstaticthumb.hicloud.com",
        "appadver.hicloud.com", "analytics.hicloud.com",
        "pps.hicloud.com",           // Huawei push used for promoted content
        "ads.petal.search",          // Petal Search sponsored results
        "adservice.cloud.dbankcloud.com",
        "adscdn.dbankcloud.com",
        "log.hicloud.com", "logservice.hicloud.com",
        // ── ZenUI (ASUS) ──────────────────────────────────────────────────
        "ads.asus.com", "adservice.asus.com", "analytics.asus.com",
        "tracking.asus.com", "log.asus.com",
        "adsupply.asus.com",
        // ── XOS / HiOS (Tecno · Infinix · Itel — Transsion) ──────────────
        // Palmsplay store ads, preloaded app promotion
        "ads.transsion.com", "adservice.transsion.com", "tracking.transsion.com",
        "stat.transsion.com", "log.transsion.com",
        "ads.tecno.com", "adservice.tecno.com", "analytics.tecno.com",
        "ads.infinixmobility.com", "adservice.infinixmobility.com",
        "analytics.infinixmobility.com",
        "palmsplay.com",             // Transsion app store ad delivery
        "cdn.palmsplay.com",
        "sdklog.transsion.com", "sdkconfig.transsion.com",
        // ── Nothing OS (Nothing) ──────────────────────────────────────────
        "ads.nothing.tech", "analytics.nothing.tech", "tracking.nothing.tech",
        "log.nothing.tech",
        // ── Pixel UI / Stock Android (Google OEM ad surfaces) ────────────
        // Pixel Launcher promoted apps, Assistant ads, Discover feed ads
        "pagead2.googlesyndication.com", // already in list — intentional duplicate-safe
        "mobile-gtm.googleapis.com",     // Google Tag Manager (ad pixels in Pixel apps)
        "adservice.google.co.in", "adservice.google.co.uk", "adservice.google.de",
        "adservice.google.fr", "adservice.google.com.br", "adservice.google.co.jp",
        // ── Cross-OEM Shared Ad Infrastructure ───────────────────────────
        // Ad mediation SDKs embedded across multiple OEM app stores
        "global-adcolony.com", "adc3-launch.adcolony.com",
        "ads.mintegral.com", "cdn-adn.mintegral.com", "api.mintegral.com",
        "report.mintegral.com", "wm-creative.mintegral.com",
        "sg-mobileapi.mobvista.com", "api.mobvista.com",   // Mintegral CDN
        "mopub.com", "ads.mopub.com",
        "adx.ads.bigo.sg",           // BigoAds (used in Vivo/Oppo stores)
        "api.adx.ads.bigo.sg",
        "ads.kwai.net", "adservice.kwai.com",  // Kwai/Kuaishou OEM integrations
        "tracking.sigmob.com", "config.sigmob.com",  // Sigmob (China OEM ad SDK)
        "api.sigmob.com", "report.sigmob.com",
        "dev.sigmob.com",
        "adt.toutiao.com", "ad.toutiao.com",  // ByteDance OEM pre-installs
        "ss-cnd.com", "lf-codisvideo.com",    // ByteDance CDN for OEM preloaded ads
        // ── YouTube & Web Video Ad Infrastructure ────────────────────────
        "ads.google.com", "ad.youtube.com", "ads.youtube.com", "s.youtube.com",
        "video-stats.l.google.com", "stats.g.doubleclick.net", "pubads.g.doubleclick.net",
        "securepubads.g.doubleclick.net", "partnerad.l.google.com", "fundingchoicesmessages.google.com",
        // ── In-App Interstitial & Center-Screen Mediation Networks ───────
        "startappservice.com", "init.startappservice.com", "events.startappservice.com",
        "inner-active.mobi", "ia.inner-active.mobi", "adsmol.im-apps.net",
        "mobile.yandex.net", "appmetrica.yandex.net", "soma.smaato.net", "smaato.net",
        "pubnative.net", "api.pubnative.net", "ogury.io", "sdk-config.ogury.io",
        "tapjoy.com", "ws.tapjoyads.com", "kidoz.net", "casalemedia.com",
        "smartyads.com", "ads.ironsrc.com", "adcolony.com", "fyber.com",
        // ── Browser Pop-Up / Pop-Under / Redirect / Push Networks ─────────
        "popads.net", "popcash.net", "exoclick.com", "exosrv.com", "juicyads.com", "adcash.com",
        "clickadu.com", "hilltopads.net", "propellerads.com", "adsterra.com", "monetag.com",
        "trafficjunky.com", "tsyndicate.com", "adxad.com", "trafficfactory.biz",
        "admaven.com", "ad-maven.com", "popmyads.com", "bidvertiser.com",
        "richpush.co", "richads.com", "daopush.com", "rollerads.com",
        "evadav.com", "clickadilla.com", "galaksion.com", "ezmob.com",
        "trafficstars.com", "onclickalgo.com", "onclickperformance.com",
        "onclickpredictv1.com", "deloplen.com", "alwingulla.com", "gloaphoo.net",
        "yllix.com", "adirk.com", "realsrv.com", "tsyndicate.net",
        "doublepimp.com", "ero-advertising.com", "zeroredirect1.com", "zeroredirect2.com",
        "rtmark.net", "ad-score.com", "wigetmedia.com", "asg.ptgncdn.com"
)
