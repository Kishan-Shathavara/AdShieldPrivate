import { useState } from 'react';
import { Info, Plus, Minus } from 'lucide-react';
import { FAQ_ITEMS, HONEST_LIMITS } from '../data/adshieldData.js';

export default function LimitsAndFaq() {
  const [openIdx, setOpenIdx] = useState(0);

  return (
    <section id="faq" className="mx-auto max-w-7xl px-4 py-20 sm:px-6 lg:px-8 lg:py-28">
      {/* Honest limits manifesto strip with subtle diagonal hazard accent */}
      <div className="clip-chamfer overflow-hidden border border-amber-signal/35 bg-carbon">
        <div className="bg-hazard-lines border-b border-amber-signal/25 px-6 py-5 sm:px-8">
          <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
            <div>
              <p className="inline-flex items-center gap-1.5 font-mono text-xs uppercase tracking-[0.2em] text-amber-signal">
                <Info className="h-4 w-4" />
                Honest engineering limits
              </p>
              <h2 className="mt-1.5 text-2xl font-extrabold text-chalk sm:text-3xl">
                No hype. What DNS blocking can — and cannot — stop.
              </h2>
            </div>
            <span className="w-fit rounded-md border border-amber-signal/40 bg-obsidian/90 px-3 py-1.5 font-mono text-[11px] font-semibold text-amber-signal">
              TRANSPARENCY FIRST
            </span>
          </div>
        </div>

        <div className="grid divide-y divide-steel/70 sm:grid-cols-2 sm:divide-y-0 lg:grid-cols-4 lg:divide-x">
          {HONEST_LIMITS.map((limit, idx) => (
            <div key={limit.title} className="p-6">
              <span className="font-mono text-[10px] font-bold tracking-widest text-amber-signal/80">
                LIMIT 0{idx + 1}
              </span>
              <h3 className="mt-2 font-display text-base font-bold text-chalk">{limit.title}</h3>
              <p className="mt-2 text-xs leading-relaxed text-ash">{limit.body}</p>
            </div>
          ))}
        </div>
      </div>

      {/* Editorial bottom-ruled FAQ */}
      <div className="mt-20 grid gap-10 lg:grid-cols-12">
        <div className="lg:col-span-4">
          <p className="font-mono text-xs uppercase tracking-[0.22em] text-glacier">04 // FAQ</p>
          <h2 className="mt-2 text-3xl font-extrabold text-chalk sm:text-4xl">
            Straight answers.
          </h2>
          <p className="mt-3 text-sm leading-relaxed text-ash">
            Everything worth knowing about zero telemetry, UPI payments, Shizuku on mobile data,
            and private GitHub Releases updates.
          </p>
        </div>

        <div className="divide-y divide-steel/80 border-y border-steel/80 lg:col-span-8">
          {FAQ_ITEMS.map((item, idx) => {
            const isOpen = idx === openIdx;
            return (
              <div key={item.q} className="transition-colors">
                <button
                  type="button"
                  onClick={() => setOpenIdx(isOpen ? -1 : idx)}
                  className="group flex w-full items-center justify-between gap-4 py-5 text-left"
                >
                  <div className="flex items-baseline gap-4">
                    <span className="font-mono text-xs font-semibold text-glacier">
                      Q.0{idx + 1}
                    </span>
                    <span className="font-display text-base font-bold text-chalk transition-colors group-hover:text-lime-signal sm:text-lg">
                      {item.q}
                    </span>
                  </div>
                  <span
                    className={`flex h-8 w-8 shrink-0 items-center justify-center rounded-full border transition-colors ${
                      isOpen
                        ? 'border-lime-signal bg-lime-signal text-obsidian'
                        : 'border-steel text-ash group-hover:border-ash'
                    }`}
                  >
                    {isOpen ? <Minus className="h-4 w-4" /> : <Plus className="h-4 w-4" />}
                  </span>
                </button>
                {isOpen && (
                  <div className="pb-6 pl-10 pr-4 text-sm leading-relaxed text-ash sm:pl-12">
                    {item.a}
                  </div>
                )}
              </div>
            );
          })}
        </div>
      </div>
    </section>
  );
}
