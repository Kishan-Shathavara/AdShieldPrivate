import { useState } from 'react';
import {
  ArrowRight,
  BrainCircuit,
  Check,
  GlobeLock,
  Network,
  PlayCircle,
  RadioTower,
  ShieldAlert,
} from 'lucide-react';
import { CORE_FEATURES } from '../data/adshieldData.js';

const ICONS = {
  'dns-vpn': GlobeLock,
  'ml-risk': BrainCircuit,
  'ad-skipper': PlayCircle,
  'link-guardian': ShieldAlert,
  'auto-reset': RadioTower,
  'web-shield': Network,
};

const ACCENT_STYLES = {
  lime: {
    text: 'text-lime-signal',
    bgSoft: 'bg-lime-signal/12',
    border: 'border-lime-signal/40',
    dot: 'bg-lime-signal',
    bar: 'bg-lime-signal',
    glow: 'from-lime-signal/20 via-lime-signal/5 to-transparent',
  },
  glacier: {
    text: 'text-glacier',
    bgSoft: 'bg-glacier/12',
    border: 'border-glacier/40',
    dot: 'bg-glacier',
    bar: 'bg-glacier',
    glow: 'from-glacier/20 via-glacier/5 to-transparent',
  },
  amber: {
    text: 'text-amber-signal',
    bgSoft: 'bg-amber-signal/12',
    border: 'border-amber-signal/40',
    dot: 'bg-amber-signal',
    bar: 'bg-amber-signal',
    glow: 'from-amber-signal/20 via-amber-signal/5 to-transparent',
  },
};

function LayerSchematic({ id }) {
  if (id === 'dns-vpn') {
    return (
      <div className="rounded-2xl border border-steel/80 bg-obsidian/90 p-4 font-mono text-[11px]">
        <div className="flex items-center justify-between text-ash">
          <span>APP QUERY</span>
          <span>LOCAL VPN</span>
          <span>OUTBOUND</span>
        </div>
        <div className="mt-3 grid grid-cols-3 items-stretch gap-2 text-center text-[10px] sm:text-[11px]">
          <div className="flex items-center justify-center rounded-lg border border-steel bg-graphite px-1.5 py-2 text-chalk">
            ads.google
          </div>
          <div className="flex items-center justify-center rounded-lg border border-coral-alert/40 bg-coral-alert/10 px-1.5 py-2 text-coral-alert">
            NXDOMAIN
          </div>
          <div className="flex items-center justify-center rounded-lg border border-steel/60 bg-carbon px-1.5 py-2 text-ash line-through">
            Blocked
          </div>
        </div>
        <div className="mt-2 grid grid-cols-3 items-stretch gap-2 text-center text-[10px] sm:text-[11px]">
          <div className="flex items-center justify-center rounded-lg border border-steel bg-graphite px-1.5 py-2 text-chalk">
            github.com
          </div>
          <div className="flex items-center justify-center rounded-lg border border-lime-signal/40 bg-lime-signal/10 px-1.5 py-2 text-lime-signal">
            CLEAN
          </div>
          <div className="flex items-center justify-center rounded-lg border border-glacier/40 bg-glacier/10 px-1.5 py-2 text-glacier">
            DoH HTTP/2
          </div>
        </div>
      </div>
    );
  }

  if (id === 'ml-risk') {
    const signals = [
      { label: 'Shannon Entropy', pct: 86, color: 'bg-glacier' },
      { label: 'Digit-Letter Alt.', pct: 74, color: 'bg-lime-signal' },
      { label: 'Rare DGA Bigrams', pct: 68, color: 'bg-amber-signal' },
    ];
    return (
      <div className="rounded-2xl border border-steel/80 bg-obsidian/90 p-4 font-mono text-[11px]">
        <div className="mb-3 flex items-center justify-between">
          <span className="text-ash">OnDeviceRiskModel.kt</span>
          <span className="text-glacier">SCORE 89/100</span>
        </div>
        <div className="space-y-2.5">
          {signals.map((s) => (
            <div key={s.label}>
              <div className="mb-1 flex justify-between text-[10px]">
                <span className="text-chalk/85">{s.label}</span>
                <span className="text-ash">{s.pct}%</span>
              </div>
              <div className="h-1.5 overflow-hidden rounded-full bg-graphite">
                <div className={`h-full rounded-full ${s.color}`} style={{ width: `${s.pct}%` }} />
              </div>
            </div>
          ))}
        </div>
      </div>
    );
  }

  if (id === 'ad-skipper') {
    return (
      <div className="rounded-2xl border border-steel/80 bg-obsidian/90 p-4 font-mono text-[11px]">
        <div className="flex flex-wrap justify-center gap-2 sm:justify-start">
          {['YouTube', 'YT Music', 'Spotify', 'Twitch', 'SoundCloud'].map((app) => (
            <span
              key={app}
              className="inline-flex items-center gap-1.5 rounded-full border border-lime-signal/30 bg-lime-signal/10 px-3 py-1.5 text-lime-signal"
            >
              <span className="h-1.5 w-1.5 rounded-full bg-lime-signal" />
              {app}
            </span>
          ))}
        </div>
        <p className="mt-3 w-full border-t border-steel/60 pt-2.5 text-[10px] text-ash">
          Scoped strictly to 5 media packages · Browser screens never inspected
        </p>
      </div>
    );
  }

  if (id === 'link-guardian') {
    return (
      <div className="rounded-2xl border border-amber-signal/35 bg-obsidian/90 p-4 font-mono text-[11px]">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <span className="text-amber-signal">QUARANTINE INTERCEPT</span>
          <span className="rounded bg-amber-signal/15 px-1.5 py-0.5 text-[10px] text-amber-signal">
            3s GATE
          </span>
        </div>
        <p className="mt-2 break-all rounded-lg border border-steel bg-graphite px-3 py-2 text-chalk">
          https://paypa<span className="text-coral-alert underline">1</span>-verify.top/login
        </p>
        <p className="mt-2 text-[10px] text-ash">
          Flagged: Levenshtein typosquatting + abuse TLD + auth keyword
        </p>
      </div>
    );
  }

  if (id === 'auto-reset') {
    return (
      <div className="rounded-2xl border border-steel/80 bg-obsidian/90 p-4 font-mono text-[11px]">
        <div className="flex items-center justify-between gap-2">
          <div className="flex items-center gap-2">
            <span className="relative flex h-2.5 w-2.5">
              <span className="animate-pulse-ring absolute inline-flex h-full w-full rounded-full bg-glacier" />
              <span className="relative inline-flex h-2.5 w-2.5 rounded-full bg-glacier" />
            </span>
            <span className="text-chalk">5s POLL · VALIDATED CHECK</span>
          </div>
          <span className="text-glacier">Wi-Fi OFF</span>
        </div>
        <div className="mt-3 grid grid-cols-3 gap-2 text-center text-[10px]">
          <div className="rounded-lg border border-lime-signal/35 bg-lime-signal/10 py-2 text-lime-signal">
            1. Root (su)
          </div>
          <div className="rounded-lg border border-glacier/35 bg-glacier/10 py-2 text-glacier">
            2. Shizuku
          </div>
          <div className="rounded-lg border border-steel bg-graphite py-2 text-chalk">
            3. Settings
          </div>
        </div>
      </div>
    );
  }

  return (
    <div className="rounded-2xl border border-steel/80 bg-obsidian/90 p-4 font-mono text-[11px]">
      <div className="flex flex-wrap items-center justify-between gap-2 border-b border-steel/70 pb-2">
        <span className="text-chalk">WebShieldActivity</span>
        <span className="rounded-full border border-amber-signal/40 bg-amber-signal/10 px-2 py-0.5 text-[10px] text-amber-signal">
          GHOST WATCHDOG 3.5s
        </span>
      </div>
      <div className="mt-3 flex flex-col items-start justify-between gap-2 sm:flex-row sm:items-center">
        <span className="break-all text-ash">onCreateWindow → popunder.xyz</span>
        <span className="shrink-0 rounded bg-coral-alert/15 px-2 py-0.5 text-[10px] text-coral-alert">
          AUTO-CLOSED
        </span>
      </div>
    </div>
  );
}

export default function FeatureMatrix() {
  const [activeId, setActiveId] = useState(CORE_FEATURES[0].id);
  const activeFeature = CORE_FEATURES.find((f) => f.id === activeId) ?? CORE_FEATURES[0];
  const ActiveIcon = ICONS[activeFeature.id] ?? GlobeLock;
  const activeStyle = ACCENT_STYLES[activeFeature.accent] ?? ACCENT_STYLES.lime;

  return (
    <section id="features" className="relative mx-auto max-w-7xl px-4 py-20 sm:px-6 lg:px-8 lg:py-28">
      <div className="flex flex-col justify-between gap-6 lg:flex-row lg:items-end">
        <div className="max-w-2xl">
          <p className="font-mono text-xs uppercase tracking-[0.22em] text-lime-signal">
            01 // Multi-layer defense
          </p>
          <h2 className="mt-3 text-3xl font-extrabold text-chalk sm:text-4xl lg:text-5xl">
            Six independent shields.{' '}
            <span className="text-stroke-chalk whitespace-nowrap">Zero cloud.</span>
          </h2>
        </div>
        <p className="max-w-md text-sm leading-relaxed text-ash sm:text-base">
          Select any defense layer below to inspect how packets, links, media ads, and dead mobile
          networks are handled directly on your device.
        </p>
      </div>

      <div className="mt-12 grid gap-8 lg:grid-cols-12 lg:items-start">
        {/* Left: Editorial numbered index */}
        <div className="min-w-0 divide-y divide-steel/70 border-y border-steel/70 lg:col-span-5">
          {CORE_FEATURES.map((feat, idx) => {
            const selected = feat.id === activeId;
            const style = ACCENT_STYLES[feat.accent] ?? ACCENT_STYLES.lime;
            const Icon = ICONS[feat.id] ?? GlobeLock;
            const num = String(idx + 1).padStart(2, '0');

            return (
              <button
                key={feat.id}
                type="button"
                onClick={() => setActiveId(feat.id)}
                className={`group relative flex w-full items-center justify-between gap-4 px-4 py-5 text-left transition-all ${
                  selected ? 'bg-carbon/90' : 'hover:bg-carbon/40'
                }`}
              >
                {/* Left active indicator bar */}
                <span
                  className={`absolute bottom-0 left-0 top-0 w-1 transition-all ${
                    selected ? style.bar : 'bg-transparent group-hover:bg-steel'
                  }`}
                />

                <div className="flex items-center gap-4">
                  <span
                    className={`font-display text-2xl font-extrabold tabular-nums transition-colors ${
                      selected ? style.text : 'text-steel group-hover:text-ash'
                    }`}
                  >
                    {num}
                  </span>
                  <div>
                    <p
                      className={`font-display text-base font-bold transition-colors sm:text-lg ${
                        selected ? 'text-chalk' : 'text-ash group-hover:text-chalk'
                      }`}
                    >
                      {feat.title}
                    </p>
                    <p className="font-mono text-[10px] uppercase tracking-widest text-ash/80">
                      {feat.badge}
                    </p>
                  </div>
                </div>

                <div className="flex items-center gap-2">
                  <Icon
                    className={`h-4 w-4 transition-colors ${
                      selected ? style.text : 'text-steel group-hover:text-ash'
                    }`}
                  />
                  <ArrowRight
                    className={`h-4 w-4 transition-transform ${
                      selected
                        ? `${style.text} translate-x-0.5`
                        : 'text-steel opacity-0 group-hover:opacity-100'
                    }`}
                  />
                </div>
              </button>
            );
          })}
        </div>

        {/* Right: Chamfered tactical spotlight stage */}
        <div className="min-w-0 lg:sticky lg:top-24 lg:col-span-7">
          <div className="clip-chamfer relative overflow-hidden border border-steel bg-carbon p-5 sm:p-8 lg:p-10">
            {/* Soft top-right radial glow tied to active shield accent */}
            <div
              className={`pointer-events-none absolute -right-24 -top-24 h-72 w-72 rounded-full bg-gradient-to-br blur-3xl ${activeStyle.glow}`}
            />

            <div className="relative">
              <div className="flex flex-wrap items-center justify-between gap-4">
                <div
                  className={`inline-flex h-14 w-14 items-center justify-center rounded-2xl border ${activeStyle.border} ${activeStyle.bgSoft} ${activeStyle.text}`}
                >
                  <ActiveIcon className="h-7 w-7" />
                </div>

                <div className="flex items-center gap-2">
                  <span className="font-mono text-xs uppercase tracking-widest text-ash">
                    {activeFeature.tag}
                  </span>
                  <span
                    className={`rounded-full border px-3 py-1 font-mono text-[11px] font-semibold ${activeStyle.border} ${activeStyle.bgSoft} ${activeStyle.text}`}
                  >
                    {activeFeature.badge}
                  </span>
                </div>
              </div>

              <h3 className="mt-6 text-2xl font-extrabold text-chalk sm:text-3xl lg:text-4xl">
                {activeFeature.title}
              </h3>
              <p className="mt-3 max-w-2xl text-sm leading-relaxed text-ash sm:text-base">
                {activeFeature.summary}
              </p>

              {/* Unique per-layer schematic preview */}
              <div className="mt-6">
                <LayerSchematic id={activeFeature.id} />
              </div>

              <ul className="mt-6 grid gap-3 border-t border-steel/70 pt-6 sm:grid-cols-2">
                {activeFeature.highlights.map((line) => (
                  <li key={line} className="flex min-w-0 items-start gap-2.5 text-sm text-chalk/90">
                    <Check className={`mt-0.5 h-4 w-4 shrink-0 ${activeStyle.text}`} />
                    <span className="min-w-0 break-words">{line}</span>
                  </li>
                ))}
              </ul>
            </div>
          </div>
        </div>
      </div>
    </section>
  );
}
