import { ArrowUpRight, CheckCircle2, ShieldCheck } from 'lucide-react';
import Navbar from './components/Navbar.jsx';
import LiveSimulator from './components/LiveSimulator.jsx';
import FeatureMatrix from './components/FeatureMatrix.jsx';
import DeepDiveTabs from './components/DeepDiveTabs.jsx';
import SetupGuide from './components/SetupGuide.jsx';
import LimitsAndFaq from './components/LimitsAndFaq.jsx';
import { APP_META } from './data/adshieldData.js';

const TRUST_METRICS = [
  { value: '0', label: 'Telemetry / Ads / Accounts' },
  { value: '6', label: 'On-Device Defense Layers' },
  { value: '38+', label: 'Banking & UPI Bypass Presets' },
  { value: '100%', label: 'Offline ML Risk Scoring' },
];

const TICKER_ITEMS = [
  'ZERO TELEMETRY',
  'IPv4 + IPv6 DNS SINKHOLE',
  'HTTP/2 DoH FORWARDING',
  '100% OFFLINE ML SCORER',
  'ONE-TAP BANKING BYPASS',
  'SHIZUKU OPTIONAL',
  'NO ROOT REQUIRED',
  'SHA-256 VERIFIED RELEASES',
];

export default function App() {
  return (
    <div id="top" className="min-h-screen bg-obsidian text-chalk">
      <Navbar />

      <main>
        {/* Hero */}
        <section className="relative overflow-hidden border-b border-steel/60">
          <div className="bg-grid-pattern pointer-events-none absolute inset-0 opacity-60" />

          <div className="relative mx-auto grid max-w-7xl items-center gap-10 px-4 pb-12 pt-10 sm:px-6 lg:grid-cols-12 lg:gap-10 lg:px-8 lg:pb-10 lg:pt-8 xl:pb-20 xl:pt-16">
            {/* Copy column */}
            <div className="min-w-0 lg:col-span-6">
              <div className="inline-flex items-center gap-2 rounded-full border border-lime-signal/35 bg-lime-signal/10 px-3.5 py-1.5 font-mono text-[11px] font-semibold text-lime-signal">
                <ShieldCheck className="h-3.5 w-3.5" />
                Personal Android 10+ · Zero Telemetry
              </div>

              <h1 className="mt-6 text-4xl font-extrabold leading-[1.04] tracking-tight text-chalk sm:text-5xl lg:text-6xl">
                Block ads at the socket.{' '}
                <span className="text-lime-signal">Keep every byte private.</span>
              </h1>

              <p className="mt-5 max-w-xl text-base leading-relaxed text-ash sm:text-lg">
                AdShield Private pairs a local IPv4/IPv6 DNS sinkhole VPN with an offline ML risk
                scorer, scoped media ad skipper, Link Guardian phishing shield, one-tap banking
                bypass, and optional Shizuku system controls.
              </p>

              <div className="mt-8 flex flex-col gap-3 sm:flex-row sm:flex-wrap sm:items-center sm:gap-3.5">
                <a
                  href={APP_META.releasesUrl}
                  target="_blank"
                  rel="noreferrer"
                  className="inline-flex w-full items-center justify-center gap-2 rounded-xl bg-lime-signal px-6 py-3.5 text-sm font-bold text-obsidian transition-all hover:bg-lime-deep sm:w-auto"
                >
                  Download Latest APK
                  <ArrowUpRight className="h-4 w-4" />
                </a>
                <a
                  href="#setup"
                  className="inline-flex w-full items-center justify-center gap-2 rounded-xl border border-steel bg-carbon px-6 py-3.5 text-sm font-semibold text-chalk transition-colors hover:border-ash/60 hover:bg-graphite sm:w-auto"
                >
                  Setup Guide
                </a>
              </div>

              {/* Compact metric strip */}
              <div className="mt-7 grid grid-cols-2 gap-4 border-t border-steel/70 pt-5 sm:grid-cols-4 lg:mt-8 lg:pt-6">
                {TRUST_METRICS.map((m) => (
                  <div key={m.label}>
                    <p className="font-display text-2xl font-extrabold text-chalk sm:text-3xl">
                      {m.value}
                    </p>
                    <p className="mt-1 text-[11px] leading-snug text-ash">{m.label}</p>
                  </div>
                ))}
              </div>
            </div>

            {/* Interactive simulator column */}
            <div className="relative min-w-0 lg:col-span-6">
              <div className="pointer-events-none absolute -inset-4 rounded-[2rem] bg-gradient-to-tr from-lime-signal/12 via-transparent to-glacier/12 blur-2xl" />
              <div className="relative">
                <LiveSimulator />
              </div>
            </div>
          </div>
        </section>

        {/* Infinite capability marquee strip */}
        <div className="overflow-hidden border-b border-steel/70 bg-carbon/90 py-3.5">
          <div className="animate-marquee items-center gap-8">
            {[...TICKER_ITEMS, ...TICKER_ITEMS].map((item, idx) => (
              <span
                key={`${item}-${idx}`}
                className="inline-flex items-center gap-8 whitespace-nowrap font-mono text-xs font-semibold tracking-[0.18em] text-chalk/80"
              >
                {item}
                <span className="h-1.5 w-1.5 rounded-full bg-lime-signal" />
              </span>
            ))}
          </div>
        </div>

        <FeatureMatrix />
        <DeepDiveTabs />
        <SetupGuide />
        <LimitsAndFaq />

        {/* Release manifest ticket CTA */}
        <section className="mx-auto max-w-7xl px-4 pb-24 sm:px-6 lg:px-8">
          <div className="clip-chamfer overflow-hidden border border-lime-signal/40 bg-carbon lg:grid lg:grid-cols-12">
            <div className="p-8 sm:p-10 lg:col-span-8">
              <p className="inline-flex items-center gap-1.5 font-mono text-xs uppercase tracking-[0.22em] text-lime-signal">
                <CheckCircle2 className="h-4 w-4" />
                Signed CI/CD Releases
              </p>
              <h2 className="mt-3 text-2xl font-extrabold text-chalk sm:text-3xl lg:text-4xl">
                Built on GitHub Actions. Verified before every install.
              </h2>
              <p className="mt-3 max-w-xl text-sm leading-relaxed text-ash">
                Every push to <code className="text-chalk">main</code> runs{' '}
                <code className="text-chalk">detekt</code>, <code className="text-chalk">lintRelease</code>,
                and unit tests across <code className="text-chalk">:core:domain</code> and{' '}
                <code className="text-chalk">:app</code>, then publishes a signed APK with SHA-256
                checksums.
              </p>

              <div className="mt-7 flex flex-col gap-3 sm:flex-row sm:flex-wrap">
                <a
                  href={APP_META.releasesUrl}
                  target="_blank"
                  rel="noreferrer"
                  className="inline-flex w-full items-center justify-center gap-2 rounded-xl bg-lime-signal px-6 py-3 text-sm font-bold text-obsidian transition-colors hover:bg-lime-deep sm:w-auto"
                >
                  Get {APP_META.version}
                  <ArrowUpRight className="h-4 w-4" />
                </a>
              </div>
            </div>

            {/* Perforated build metadata stub */}
            <div className="flex flex-col justify-between border-t border-dashed border-steel bg-obsidian/90 p-8 font-mono text-xs lg:col-span-4 lg:border-l lg:border-t-0">
              <div>
                <p className="text-[10px] uppercase tracking-[0.22em] text-ash">
                  Release Manifest
                </p>
                <p className="mt-2 font-display text-3xl font-extrabold text-lime-signal">
                  {APP_META.version}
                </p>
              </div>

              <div className="mt-6 space-y-2.5 border-t border-steel/70 pt-5 text-[11px]">
                <div className="flex justify-between">
                  <span className="text-ash">MIN ANDROID</span>
                  <span className="text-chalk">10 (API 29)</span>
                </div>
                <div className="flex justify-between">
                  <span className="text-ash">STATIC CHECK</span>
                  <span className="text-glacier">detekt + lint</span>
                </div>
                <div className="flex justify-between">
                  <span className="text-ash">CHECKSUM</span>
                  <span className="text-chalk">SHA-256</span>
                </div>
                <div className="flex justify-between">
                  <span className="text-ash">TELEMETRY</span>
                  <span className="text-lime-signal">NONE (0)</span>
                </div>
              </div>
            </div>
          </div>
        </section>
      </main>

      <footer className="border-t border-steel/70 bg-carbon/70">
        <div className="mx-auto flex max-w-7xl flex-col items-start justify-between gap-4 px-4 py-8 text-xs text-ash sm:flex-row sm:items-center sm:px-6 lg:px-8">
          <div className="flex items-center gap-2.5">
            <img src="./adshield_logo.svg" alt="" className="h-6 w-6 rounded-md" />
            <span>
              <strong className="text-chalk">AdShield Private</strong> ·{' '}
              <a
                href={APP_META.repoUrl}
                target="_blank"
                rel="noreferrer"
                className="text-lime-signal underline-offset-2 hover:underline"
              >
                By Kishan Shathavara - GitHub
              </a>
            </span>
          </div>
          <div className="flex flex-wrap items-center gap-5">
            <a
              href={APP_META.webShieldGuideUrl}
              target="_blank"
              rel="noreferrer"
              className="hover:text-chalk"
            >
              Web Shield Guide
            </a>
            <a href={APP_META.changelogUrl} target="_blank" rel="noreferrer" className="hover:text-chalk">
              Release Notes
            </a>
          </div>
        </div>
      </footer>
    </div>
  );
}
