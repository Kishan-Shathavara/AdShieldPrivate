import { useState } from 'react';
import {
  AlertTriangle,
  CheckCircle2,
  Copy,
  Check,
  Landmark,
  Lock,
  Smartphone,
  Sparkles,
  Terminal,
} from 'lucide-react';
import {
  BANKING_GROUPS,
  OEM_BRANDS,
  SHIZUKU_AUTO_FIXES,
  SHIZUKU_UNLOCKED_CONTROLS,
} from '../data/adshieldData.js';

const TABS = [
  { id: 'shizuku', label: 'Shizuku Support', icon: Sparkles },
  { id: 'banking', label: 'Banking & UPI Bypass', icon: Landmark },
  { id: 'oem', label: 'Phone-Maker Ads', icon: Smartphone },
  { id: 'privacy', label: 'Privacy & Updates', icon: Lock },
];

export default function DeepDiveTabs() {
  const [activeTab, setActiveTab] = useState('shizuku');
  const [shizukuOn, setShizukuOn] = useState(true);
  const [brandId, setBrandId] = useState('xiaomi');
  const [copiedCmd, setCopiedCmd] = useState(false);

  const selectedBrand = OEM_BRANDS.find((b) => b.id === brandId) ?? OEM_BRANDS[0];

  const handleCopy = (text) => {
    navigator.clipboard?.writeText(text);
    setCopiedCmd(true);
    setTimeout(() => setCopiedCmd(false), 1800);
  };

  return (
    <section id="deep-dive" className="mx-auto max-w-7xl px-4 py-20 sm:px-6 lg:px-8 lg:py-24">
      <div className="flex flex-col justify-between gap-6 lg:flex-row lg:items-end">
        <div className="max-w-2xl">
          <p className="font-mono text-xs uppercase tracking-[0.22em] text-glacier">
            02 // Power-user console
          </p>
          <h2 className="mt-3 text-3xl font-extrabold text-chalk sm:text-4xl lg:text-5xl">
            Built for real phones, real banks, real quirks.
          </h2>
        </div>
      </div>

      {/* Console container with integrated top tab rail */}
      <div className="mt-10 overflow-hidden rounded-3xl border border-steel bg-carbon/90 shadow-2xl shadow-black/40">
        <div className="flex items-center justify-between gap-3 border-b border-steel bg-obsidian/90 px-2 pt-2 sm:px-6 sm:pt-3">
          <div className="no-scrollbar flex flex-nowrap gap-1 overflow-x-auto">
            {TABS.map((tab) => {
              const Icon = tab.icon;
              const active = tab.id === activeTab;
              return (
                <button
                  key={tab.id}
                  type="button"
                  onClick={() => setActiveTab(tab.id)}
                  className={`relative inline-flex shrink-0 items-center gap-1.5 whitespace-nowrap px-3 py-3 text-xs font-semibold transition-colors sm:px-3.5 md:px-3.5 lg:gap-2 lg:px-4 lg:text-sm ${
                    active ? 'text-lime-signal' : 'text-ash hover:text-chalk'
                  }`}
                >
                  <Icon className="h-4 w-4 shrink-0" />
                  <span>{tab.label}</span>
                  {active && (
                    <span className="absolute bottom-0 left-0 right-0 h-0.5 bg-lime-signal" />
                  )}
                </button>
              );
            })}
          </div>

          <div className="hidden shrink-0 items-center gap-2 pb-3 font-mono text-[10px] uppercase tracking-widest text-ash lg:flex">
            <span className="h-2 w-2 rounded-full bg-glacier" />
            ENGINE CONSOLE
          </div>
        </div>

        <div className="p-5 sm:p-8 lg:p-10">
        {activeTab === 'shizuku' && (
          <div className="grid gap-8 lg:grid-cols-12">
            <div className="lg:col-span-5">
              <div className="inline-flex items-center gap-2 rounded-full border border-lime-signal/35 bg-lime-signal/10 px-3 py-1 font-mono text-[11px] font-semibold text-lime-signal">
                Optional · Single Master Toggle
              </div>
              <h3 className="mt-4 text-2xl font-bold text-chalk sm:text-3xl">
                One switch unlocks 6 privileged controls.
              </h3>
              <p className="mt-3 text-sm leading-relaxed text-ash sm:text-[15px]">
                Under <strong className="text-chalk">ENGINE → Shizuku Support (Optional)</strong>,
                AdShield detects whether Shizuku is installed and running. Turn it OFF (or don’t
                install Shizuku) and the app behaves 100% normally with zero errors.
              </p>

              {/* Interactive master toggle preview */}
              <div className="mt-6 flex items-center justify-between rounded-2xl border border-steel bg-obsidian p-4">
                <div>
                  <p className="font-display text-sm font-bold text-chalk">
                    Shizuku Support (Master)
                  </p>
                  <p className="font-mono text-[11px] text-ash">
                    {shizukuOn
                      ? 'ACTIVE — 3 auto-fixes + 3 controls unlocked'
                      : 'OFF — 100% standard non-privileged mode'}
                  </p>
                </div>
                <button
                  type="button"
                  onClick={() => setShizukuOn((v) => !v)}
                  className={`relative inline-flex h-8 w-14 shrink-0 items-center rounded-full border transition-colors ${
                    shizukuOn ? 'border-lime-signal bg-lime-signal' : 'border-steel bg-graphite'
                  }`}
                  aria-label="Toggle Shizuku support preview"
                >
                  <span
                    className={`inline-block h-6 w-6 transform rounded-full bg-obsidian transition-transform ${
                      shizukuOn ? 'translate-x-7' : 'translate-x-1'
                    }`}
                  />
                </button>
              </div>

              <p className="mt-4 text-xs leading-relaxed text-ash">
                <strong className="text-amber-signal">Wi-Fi note:</strong> Wireless debugging is
                only required to <em>start</em> Shizuku. Once running, it stays alive on mobile data
                until you reboot (set Shizuku Battery Saver to “No restrictions”).
              </p>
            </div>

            <div className="grid gap-4 sm:grid-cols-2 lg:col-span-7">
              <div
                className={`rounded-2xl border p-5 transition-all ${
                  shizukuOn
                    ? 'border-glacier/35 bg-obsidian/90 opacity-100'
                    : 'border-steel/60 bg-obsidian/40 opacity-50'
                }`}
              >
                <p className="font-mono text-[11px] uppercase tracking-wider text-glacier">
                  Auto-applied once when READY
                </p>
                <div className="mt-4 space-y-4">
                  {SHIZUKU_AUTO_FIXES.map((item) => (
                    <div key={item.title} className="flex gap-3">
                      <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0 text-glacier" />
                      <div>
                        <p className="text-sm font-semibold text-chalk">{item.title}</p>
                        <p className="mt-0.5 text-xs leading-relaxed text-ash">{item.detail}</p>
                      </div>
                    </div>
                  ))}
                </div>
              </div>

              <div
                className={`rounded-2xl border p-5 transition-all ${
                  shizukuOn
                    ? 'border-lime-signal/35 bg-obsidian/90 opacity-100'
                    : 'border-steel/60 bg-obsidian/40 opacity-50'
                }`}
              >
                <p className="font-mono text-[11px] uppercase tracking-wider text-lime-signal">
                  Unlocked user controls
                </p>
                <div className="mt-4 space-y-4">
                  {SHIZUKU_UNLOCKED_CONTROLS.map((item) => (
                    <div key={item.title} className="flex gap-3">
                      <Sparkles className="mt-0.5 h-4 w-4 shrink-0 text-lime-signal" />
                      <div>
                        <p className="text-sm font-semibold text-chalk">{item.title}</p>
                        <p className="mt-0.5 text-xs leading-relaxed text-ash">{item.detail}</p>
                      </div>
                    </div>
                  ))}
                </div>
              </div>
            </div>
          </div>
        )}

        {activeTab === 'banking' && (
          <div className="grid gap-8 lg:grid-cols-12">
            <div className="lg:col-span-5">
              <div className="inline-flex items-center gap-2 rounded-full border border-glacier/35 bg-glacier/10 px-3 py-1 font-mono text-[11px] font-semibold text-glacier">
                38+ Curated Indian & Global Apps
              </div>
              <h3 className="mt-4 text-2xl font-bold text-chalk sm:text-3xl">
                One-tap Banking & UPI VPN bypass.
              </h3>
              <p className="mt-3 text-sm leading-relaxed text-ash sm:text-[15px]">
                Strict payment apps often fail when they detect a VPN tunnel or active Accessibility
                service. AdShield’s <strong className="text-chalk">BankingApps</strong> preset
                automatically finds installed payment apps on your phone and adds them to Bypassed
                Apps in one tap — followed by a one-tap{' '}
                <strong className="text-chalk">Restart VPN</strong> banner.
              </p>

              <div className="mt-6 rounded-2xl border border-amber-signal/35 bg-amber-signal/10 p-4">
                <div className="flex items-start gap-3">
                  <AlertTriangle className="mt-0.5 h-5 w-5 shrink-0 text-amber-signal" />
                  <p className="text-xs leading-relaxed text-chalk/90">
                    If a bank still complains at launch, it may check whether <em>any</em>{' '}
                    Accessibility service is enabled. Flip the{' '}
                    <strong>Ad Skipper Quick Settings tile</strong> OFF while paying, then toggle
                    it right back ON afterward.
                  </p>
                </div>
              </div>
            </div>

            <div className="space-y-4 lg:col-span-7">
              {BANKING_GROUPS.map((group) => (
                <div key={group.group} className="rounded-2xl border border-steel bg-obsidian/80 p-5">
                  <p className="font-mono text-[11px] uppercase tracking-wider text-ash">
                    {group.group}
                  </p>
                  <div className="mt-3 flex flex-wrap gap-2">
                    {group.apps.map((app) => (
                      <span
                        key={app}
                        className="rounded-lg border border-steel/80 bg-graphite px-3 py-1.5 text-xs font-medium text-chalk"
                      >
                        {app}
                      </span>
                    ))}
                  </div>
                </div>
              ))}
            </div>
          </div>
        )}

        {activeTab === 'oem' && (
          <div className="grid gap-8 lg:grid-cols-12">
            <div className="lg:col-span-5">
              <h3 className="text-2xl font-bold text-chalk sm:text-3xl">
                Phone-maker ads, honestly handled.
              </h3>
              <p className="mt-3 text-sm leading-relaxed text-ash sm:text-[15px]">
                AdShield auto-detects your device brand and offers matching HaGeZi native blocklists
                (off by default). Select your brand to see what applies.
              </p>

              <div className="mt-5 grid grid-cols-1 gap-2 sm:grid-cols-2">
                {OEM_BRANDS.map((brand) => {
                  const active = brand.id === brandId;
                  return (
                    <button
                      key={brand.id}
                      type="button"
                      onClick={() => setBrandId(brand.id)}
                      className={`rounded-xl border px-3.5 py-2.5 text-left text-xs font-semibold transition-all ${
                        active
                          ? 'border-lime-signal bg-lime-signal/15 text-lime-signal'
                          : 'border-steel bg-obsidian/70 text-ash hover:text-chalk'
                      }`}
                    >
                      {brand.name}
                    </button>
                  );
                })}
              </div>
            </div>

            <div className="flex flex-col justify-between rounded-2xl border border-steel bg-obsidian/90 p-6 lg:col-span-7">
              <div>
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <h4 className="text-xl font-bold text-chalk">{selectedBrand.name}</h4>
                  <span className="rounded-full border border-glacier/35 bg-glacier/10 px-3 py-0.5 font-mono text-[11px] font-semibold text-glacier">
                    {selectedBrand.status}
                  </span>
                </div>
                <p className="mt-2 font-mono text-xs text-lime-signal">{selectedBrand.list}</p>
                <p className="mt-4 text-sm leading-relaxed text-chalk/85">{selectedBrand.note}</p>

                {selectedBrand.warning && (
                  <div className="mt-5 flex items-start gap-3 rounded-xl border border-amber-signal/35 bg-amber-signal/10 p-3.5">
                    <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0 text-amber-signal" />
                    <p className="text-xs leading-relaxed text-chalk/90">{selectedBrand.warning}</p>
                  </div>
                )}
              </div>

              {selectedBrand.adb && (
                <div className="mt-6 rounded-xl border border-steel bg-carbon p-3.5">
                  <div className="flex items-center justify-between gap-2">
                    <span className="inline-flex items-center gap-1.5 font-mono text-[10px] uppercase tracking-wider text-ash">
                      <Terminal className="h-3.5 w-3.5" />
                      Power-user ADB check
                    </span>
                    <button
                      type="button"
                      onClick={() => handleCopy(selectedBrand.adb)}
                      className="inline-flex items-center gap-1 rounded-md border border-steel px-2 py-1 font-mono text-[10px] text-chalk hover:border-lime-signal"
                    >
                      {copiedCmd ? <Check className="h-3 w-3 text-lime-signal" /> : <Copy className="h-3 w-3" />}
                      {copiedCmd ? 'Copied' : 'Copy'}
                    </button>
                  </div>
                  <code className="mt-2 block whitespace-pre-wrap break-all font-mono text-xs text-lime-signal">
                    {selectedBrand.adb}
                  </code>
                </div>
              )}
            </div>
          </div>
        )}

        {activeTab === 'privacy' && (
          <div className="grid gap-6 lg:grid-cols-3">
            <div className="min-w-0 rounded-2xl border border-steel bg-obsidian/85 p-5">
              <p className="font-mono text-[11px] uppercase tracking-wider text-lime-signal">
                Local-Only Storage
              </p>
              <h4 className="mt-2 text-lg font-bold text-chalk">Zero telemetry. Zero accounts.</h4>
              <p className="mt-2 text-sm leading-relaxed text-ash">
                DNS query logs stay exclusively in local Room SQLite, can be limited to blocked
                entries only, auto-prune over time, and are excluded from Android cloud backups.
              </p>
            </div>

            <div className="min-w-0 rounded-2xl border border-steel bg-obsidian/85 p-5">
              <p className="font-mono text-[11px] uppercase tracking-wider text-glacier">
                In-App Updater
              </p>
              <h4 className="mt-2 text-lg font-bold text-chalk">SHA-256 verified installs</h4>
              <p className="mt-2 text-sm leading-relaxed text-ash">
                Checks public GitHub Releases directly with zero tokens baked into the APK, DoH DNS
                fallback, 12-hour notifications, and{' '}
                <code className="break-all text-chalk">FileProvider</code> APK launch.
              </p>
            </div>

            <div className="min-w-0 rounded-2xl border border-steel bg-obsidian/85 p-5">
              <p className="font-mono text-[11px] uppercase tracking-wider text-amber-signal">
                Crash Diagnostics
              </p>
              <h4 className="mt-2 text-lg font-bold text-chalk">No third-party crash SDK</h4>
              <p className="mt-2 text-sm leading-relaxed text-ash">
                Uncaught stack traces write strictly to{' '}
                <code className="break-all text-chalk">filesDir/last_crash.txt</code> with View /
                Copy / Clear controls inside <strong className="text-chalk">ENGINE → About</strong>.
              </p>
            </div>
          </div>
        )}
        </div>
      </div>
    </section>
  );
}
