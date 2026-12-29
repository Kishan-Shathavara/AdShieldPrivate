import { useState } from 'react';
import { Menu, X, ArrowUpRight } from 'lucide-react';
import { APP_META } from '../data/adshieldData.js';

const NAV_LINKS = [
  { label: 'Features', href: '#features' },
  { label: 'Deep Dive', href: '#deep-dive' },
  { label: 'Setup', href: '#setup' },
  { label: 'Limits & FAQ', href: '#faq' },
];

export default function Navbar() {
  const [open, setOpen] = useState(false);

  return (
    <header className="sticky top-0 z-50 border-b border-steel/70 bg-obsidian/80 backdrop-blur-xl">
      <div className="mx-auto flex h-16 max-w-7xl items-center justify-between px-4 sm:px-6 lg:px-8">
        <a href="#top" className="group flex items-center gap-3">
          <img
            src="./adshield_logo.svg"
            alt="AdShield Private"
            className="h-9 w-9 rounded-xl border border-steel/80 bg-carbon transition-transform duration-200 group-hover:scale-105"
          />
          <div className="flex flex-col leading-none">
            <span className="font-display text-base font-bold tracking-tight text-chalk">
              AdShield <span className="text-lime-signal">Private</span>
            </span>
            <span className="font-mono text-[10px] tracking-wider text-ash uppercase">
              {APP_META.version} · {APP_META.minAndroid}
            </span>
          </div>
        </a>

        <nav className="hidden items-center gap-7 lg:flex">
          {NAV_LINKS.map((link) => (
            <a
              key={link.href}
              href={link.href}
              className="text-sm font-medium text-ash transition-colors hover:text-chalk"
            >
              {link.label}
            </a>
          ))}
        </nav>

        <div className="hidden items-center gap-3 lg:flex">
          <a
            href={APP_META.repoUrl}
            target="_blank"
            rel="noreferrer"
            className="rounded-lg border border-steel px-3.5 py-2 text-xs font-semibold text-chalk transition-colors hover:border-ash/60 hover:bg-graphite"
          >
            GitHub
          </a>
          <a
            href={APP_META.releasesUrl}
            target="_blank"
            rel="noreferrer"
            className="inline-flex items-center gap-1.5 rounded-lg bg-lime-signal px-3.5 py-2 text-xs font-bold text-obsidian transition-colors hover:bg-lime-deep"
          >
            Latest APK
            <ArrowUpRight className="h-3.5 w-3.5" />
          </a>
        </div>

        <button
          type="button"
          onClick={() => setOpen((v) => !v)}
          aria-label="Toggle navigation menu"
          className="inline-flex h-10 w-10 items-center justify-center rounded-lg border border-steel text-chalk lg:hidden"
        >
          {open ? <X className="h-5 w-5" /> : <Menu className="h-5 w-5" />}
        </button>
      </div>

      {open && (
        <div className="border-t border-steel/70 bg-carbon px-4 pb-5 pt-3 lg:hidden">
          <div className="flex flex-col gap-1">
            {NAV_LINKS.map((link) => (
              <a
                key={link.href}
                href={link.href}
                onClick={() => setOpen(false)}
                className="rounded-lg px-3 py-2.5 text-sm font-medium text-ash hover:bg-graphite hover:text-chalk"
              >
                {link.label}
              </a>
            ))}
          </div>
          <div className="mt-4 flex gap-2.5">
            <a
              href={APP_META.repoUrl}
              target="_blank"
              rel="noreferrer"
              className="flex-1 rounded-lg border border-steel px-3 py-2.5 text-center text-xs font-semibold text-chalk"
            >
              GitHub Repo
            </a>
            <a
              href={APP_META.releasesUrl}
              target="_blank"
              rel="noreferrer"
              className="flex-1 rounded-lg bg-lime-signal px-3 py-2.5 text-center text-xs font-bold text-obsidian"
            >
              Latest APK
            </a>
          </div>
        </div>
      )}
    </header>
  );
}
