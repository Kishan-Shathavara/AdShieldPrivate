import { useMemo, useState } from 'react';
import { Activity, ShieldAlert, ShieldCheck, ShieldOff, Zap } from 'lucide-react';
import { SENSITIVITY_LEVELS, SIMULATOR_DOMAINS } from '../data/adshieldData.js';

export default function LiveSimulator() {
  const [shieldOn, setShieldOn] = useState(true);
  const [sensitivityId, setSensitivityId] = useState('balanced');
  const [selectedIndex, setSelectedIndex] = useState(0);

  const sensitivity = useMemo(
    () => SENSITIVITY_LEVELS.find((s) => s.id === sensitivityId) ?? SENSITIVITY_LEVELS[1],
    [sensitivityId]
  );

  const evaluate = (entry) => {
    if (!shieldOn) {
      return {
        label: 'EXPOSED',
        badgeClass: 'bg-steel/70 text-ash border-steel',
        detail: 'Firewall paused — query resolves directly via system DNS.',
      };
    }
    if (entry.verdict === 'bypassed') {
      return {
        label: 'BYPASSED',
        badgeClass: 'bg-glacier/15 text-glacier border-glacier/35',
        detail: entry.reason,
      };
    }
    if (entry.verdict === 'blocked') {
      return {
        label: 'NXDOMAIN',
        badgeClass: 'bg-coral-alert/15 text-coral-alert border-coral-alert/35',
        detail: entry.reason,
      };
    }
    if (entry.verdict === 'quarantine') {
      return {
        label: 'QUARANTINE',
        badgeClass: 'bg-amber-signal/15 text-amber-signal border-amber-signal/35',
        detail: entry.reason,
      };
    }
    if (entry.verdict === 'ml') {
      if (entry.baseScore >= sensitivity.threshold) {
        return {
          label: 'AI-DETECTED',
          badgeClass: 'bg-lime-signal/15 text-lime-signal border-lime-signal/40',
          detail: `${entry.reason} Score ${entry.baseScore} ≥ threshold ${sensitivity.threshold}.`,
        };
      }
      return {
        label: 'ALLOWED',
        badgeClass: 'bg-glacier/15 text-glacier border-glacier/35',
        detail: `Score ${entry.baseScore} < ${sensitivity.label} threshold (${sensitivity.threshold}). Switch to Strict to block.`,
      };
    }
    return {
      label: 'DoH OK',
      badgeClass: 'bg-glacier/15 text-glacier border-glacier/35',
      detail: entry.reason,
    };
  };

  const activeEntry = SIMULATOR_DOMAINS[selectedIndex];
  const activeResult = evaluate(activeEntry);

  return (
    <div className="relative overflow-hidden rounded-3xl border border-steel bg-carbon/90 p-4 shadow-2xl shadow-black/50 backdrop-blur sm:p-6">
      {/* Top status bar */}
      <div className="flex items-center justify-between gap-3 border-b border-steel/80 pb-4">
        <div className="flex min-w-0 items-center gap-3">
          <div
            className={`flex h-10 w-10 shrink-0 items-center justify-center rounded-xl border transition-colors ${
              shieldOn
                ? 'border-lime-signal/40 bg-lime-signal/15 text-lime-signal'
                : 'border-steel bg-graphite text-ash'
            }`}
          >
            {shieldOn ? <ShieldCheck className="h-5 w-5" /> : <ShieldOff className="h-5 w-5" />}
          </div>
          <div className="min-w-0">
            <p className="truncate font-mono text-[10px] uppercase tracking-widest text-ash sm:text-[11px]">
              Pipeline Preview
            </p>
            <p className="font-display text-xs font-bold text-chalk sm:text-sm">
              {shieldOn ? 'DNS Firewall Engaged' : 'Firewall Paused'}
            </p>
          </div>
        </div>

        <button
          type="button"
          onClick={() => setShieldOn((v) => !v)}
          className={`relative inline-flex h-8 w-14 shrink-0 items-center rounded-full border transition-colors ${
            shieldOn
              ? 'border-lime-signal bg-lime-signal'
              : 'border-steel bg-graphite'
          }`}
          aria-label="Toggle simulated firewall"
        >
          <span
            className={`inline-block h-6 w-6 transform rounded-full bg-obsidian transition-transform ${
              shieldOn ? 'translate-x-7' : 'translate-x-1'
            }`}
          />
        </button>
      </div>

      {/* ML Sensitivity selector */}
      <div className="mt-4">
        <div className="flex items-center justify-between text-xs">
          <span className="inline-flex items-center gap-1.5 font-mono uppercase tracking-wider text-ash">
            <Zap className="h-3.5 w-3.5 text-glacier" />
            ML Risk Sensitivity
          </span>
          <span className="font-mono text-glacier">Threshold ≥ {sensitivity.threshold}</span>
        </div>
        <div className="mt-2 grid grid-cols-3 gap-2">
          {SENSITIVITY_LEVELS.map((level) => {
            const active = level.id === sensitivityId;
            return (
              <button
                key={level.id}
                type="button"
                onClick={() => setSensitivityId(level.id)}
                className={`rounded-xl border px-3 py-2 text-xs font-semibold transition-all ${
                  active
                    ? 'border-lime-signal bg-lime-signal/15 text-lime-signal'
                    : 'border-steel bg-graphite/70 text-ash hover:border-ash/50 hover:text-chalk'
                }`}
              >
                {level.label}
              </button>
            );
          })}
        </div>
        <p className="mt-2 text-[11px] text-ash">{sensitivity.note}</p>
      </div>

      {/* Simulated DNS query stream */}
      <div className="mt-4 space-y-1.5">
        {SIMULATOR_DOMAINS.map((item, idx) => {
          const res = evaluate(item);
          const isSelected = idx === selectedIndex;
          return (
            <button
              key={item.domain}
              type="button"
              onClick={() => setSelectedIndex(idx)}
              className={`flex w-full min-w-0 items-center justify-between gap-2 rounded-xl border px-3 py-2.5 text-left transition-all sm:gap-3 sm:px-3.5 ${
                isSelected
                  ? 'border-chalk/30 bg-graphite'
                  : 'border-steel/60 bg-obsidian/60 hover:border-steel'
              }`}
            >
              <div className="min-w-0 flex-1">
                <p className="truncate font-mono text-[11px] font-medium text-chalk sm:text-xs">
                  {item.domain}
                </p>
                <p className="truncate text-[10px] text-ash sm:text-[11px]">{item.category}</p>
              </div>
              <span
                className={`shrink-0 rounded-md border px-1.5 py-0.5 font-mono text-[9px] font-semibold tracking-wider sm:px-2 sm:text-[10px] ${res.badgeClass}`}
              >
                {res.label}
              </span>
            </button>
          );
        })}
      </div>

      {/* Verdict detail readout */}
      <div className="mt-4 rounded-2xl border border-steel/80 bg-obsidian/90 p-3.5">
        <div className="flex flex-wrap items-center justify-between gap-x-4 gap-y-1">
          <span className="inline-flex min-w-0 items-center gap-1.5 font-mono text-[11px] text-ash">
            {activeEntry.verdict === 'quarantine' ? (
              <ShieldAlert className="h-3.5 w-3.5 shrink-0 text-amber-signal" />
            ) : (
              <Activity className="h-3.5 w-3.5 shrink-0 text-lime-signal" />
            )}
            <span className="truncate">
              Stage: <strong className="text-chalk">{activeEntry.stage}</strong>
            </span>
          </span>
          <span className="shrink-0 font-mono text-[11px] text-ash">
            ML Risk: <strong className="text-chalk">{activeEntry.baseScore}/100</strong>
          </span>
        </div>
        <p className="mt-1.5 text-xs leading-relaxed text-chalk/90">{activeResult.detail}</p>
      </div>
    </div>
  );
}
