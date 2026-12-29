import { useState } from 'react';
import { Check, CheckCircle2, Circle, Copy, Terminal } from 'lucide-react';
import { SETUP_STEPS } from '../data/adshieldData.js';

export default function SetupGuide() {
  const [copiedStep, setCopiedStep] = useState(null);
  const [doneSteps, setDoneSteps] = useState([]);

  const copyCommand = (stepId, command) => {
    navigator.clipboard?.writeText(command);
    setCopiedStep(stepId);
    setTimeout(() => setCopiedStep(null), 1800);
  };

  const toggleDone = (stepId) => {
    setDoneSteps((prev) =>
      prev.includes(stepId) ? prev.filter((id) => id !== stepId) : [...prev, stepId]
    );
  };

  const progressPct = Math.round((doneSteps.length / SETUP_STEPS.length) * 100);

  return (
    <section id="setup" className="mx-auto max-w-7xl px-4 py-20 sm:px-6 lg:px-8 lg:py-28">
      <div className="flex flex-col justify-between gap-6 border-b border-steel/70 pb-8 lg:flex-row lg:items-end">
        <div className="max-w-2xl">
          <p className="font-mono text-xs uppercase tracking-[0.22em] text-lime-signal">
            03 // First-run guide
          </p>
          <h2 className="mt-3 text-3xl font-extrabold text-chalk sm:text-4xl lg:text-5xl">
            Up and blocking in four steps.
          </h2>
        </div>

        {/* Interactive setup progress readout */}
        <div className="w-full max-w-xs rounded-2xl border border-steel bg-carbon p-4">
          <div className="flex items-center justify-between font-mono text-[11px]">
            <span className="text-ash">SETUP CHECKLIST</span>
            <span className="font-bold text-lime-signal">{progressPct}%</span>
          </div>
          <div className="mt-2 h-2 overflow-hidden rounded-full bg-obsidian">
            <div
              className="h-full rounded-full bg-lime-signal transition-all duration-300"
              style={{ width: `${progressPct}%` }}
            />
          </div>
          <p className="mt-2 text-[11px] text-ash">
            {doneSteps.length === SETUP_STEPS.length
              ? 'All set — AdShield is configured cleanly.'
              : 'Click any step circle to track your setup.'}
          </p>
        </div>
      </div>

      {/* Vertical stepped timeline rail */}
      <div className="relative mt-12">
        {/* Continuous vertical rail */}
        <div className="absolute bottom-4 left-5 top-4 w-px bg-gradient-to-b from-lime-signal via-steel to-transparent md:left-1/2 md:-translate-x-1/2" />

        <div className="space-y-10">
          {SETUP_STEPS.map((item, idx) => {
            const isDone = doneSteps.includes(item.step);
            const isRight = idx % 2 === 1;

            return (
              <div
                key={item.step}
                className="relative grid grid-cols-1 gap-6 pl-14 md:grid-cols-2 md:gap-12 md:pl-0"
              >
                {/* Node dot on center rail */}
                <button
                  type="button"
                  onClick={() => toggleDone(item.step)}
                  aria-label={`Mark step ${item.step} ${isDone ? 'incomplete' : 'done'}`}
                  className={`absolute left-1.5 top-3 z-10 flex h-8 w-8 items-center justify-center rounded-full border-2 transition-all md:left-1/2 md:-translate-x-1/2 ${
                    isDone
                      ? 'border-lime-signal bg-lime-signal text-obsidian'
                      : 'border-steel bg-obsidian text-ash hover:border-lime-signal hover:text-lime-signal'
                  }`}
                >
                  {isDone ? <CheckCircle2 className="h-4 w-4" /> : <Circle className="h-3.5 w-3.5" />}
                </button>

                {/* Step card placed alternating left/right on desktop */}
                <div className={`min-w-0 ${isRight ? 'md:col-start-2' : 'md:col-start-1'}`}>
                  <div
                    className={`rounded-2xl border p-5 text-left transition-all sm:p-6 ${
                      isDone
                        ? 'border-lime-signal/45 bg-carbon'
                        : 'border-steel bg-carbon/80 hover:border-ash/50'
                    }`}
                  >
                    <div className="flex items-center justify-between gap-4">
                      <span
                        className={`font-display text-4xl font-extrabold leading-none ${
                          isDone ? 'text-stroke-lime' : 'text-stroke-chalk'
                        }`}
                      >
                        {item.step}
                      </span>
                      <button
                        type="button"
                        onClick={() => toggleDone(item.step)}
                        className={`rounded-full border px-3 py-1 font-mono text-[10px] font-semibold uppercase tracking-wider transition-colors ${
                          isDone
                            ? 'border-lime-signal/40 bg-lime-signal/15 text-lime-signal'
                            : 'border-steel text-ash hover:text-chalk'
                        }`}
                      >
                        {isDone ? 'Done' : 'Mark done'}
                      </button>
                    </div>

                    <h3 className="mt-4 text-xl font-bold text-chalk">{item.title}</h3>
                    <p className="mt-2 text-sm leading-relaxed text-ash">{item.description}</p>

                    {item.command && (
                      <div className="mt-4 rounded-xl border border-steel bg-obsidian p-3.5 text-left">
                        <div className="flex items-center justify-between gap-2">
                          <span className="inline-flex items-center gap-1.5 font-mono text-[10px] uppercase tracking-wider text-ash">
                            <Terminal className="h-3.5 w-3.5" />
                            Run once via ADB
                          </span>
                          <button
                            type="button"
                            onClick={() => copyCommand(item.step, item.command)}
                            className="inline-flex items-center gap-1 rounded-md border border-steel px-2 py-1 font-mono text-[10px] text-chalk transition-colors hover:border-lime-signal"
                          >
                            {copiedStep === item.step ? (
                              <Check className="h-3 w-3 text-lime-signal" />
                            ) : (
                              <Copy className="h-3 w-3" />
                            )}
                            {copiedStep === item.step ? 'Copied' : 'Copy'}
                          </button>
                        </div>
                        <code className="mt-2 block whitespace-pre-wrap break-all font-mono text-xs leading-relaxed text-lime-signal">
                          {item.command}
                        </code>
                      </div>
                    )}

                    <p className="mt-4 rounded-lg border border-glacier/25 bg-glacier/8 px-3 py-2 text-left font-mono text-[11px] text-glacier">
                      Tip: {item.tip}
                    </p>
                  </div>
                </div>
              </div>
            );
          })}
        </div>
      </div>
    </section>
  );
}
