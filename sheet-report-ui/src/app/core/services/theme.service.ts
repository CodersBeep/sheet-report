import { Injectable, signal } from '@angular/core';

export type ThemeChoice = 'system' | 'light' | 'dark';
const KEY = 'sr.theme';

/** Light, dark, or follow the operating system. Stored per browser. */
@Injectable({ providedIn: 'root' })
export class ThemeService {
  readonly choice = signal<ThemeChoice>(this.load());

  constructor() { this.apply(this.choice()); }

  set(choice: ThemeChoice): void {
    this.choice.set(choice);
    try { localStorage.setItem(KEY, choice); } catch { /* private mode: applies for this visit only */ }
    this.apply(choice);
  }

  private apply(choice: ThemeChoice): void {
    const root = document.documentElement;
    if (choice === 'system') root.removeAttribute('data-theme'); else root.setAttribute('data-theme', choice);
  }

  private load(): ThemeChoice {
    try { const v = localStorage.getItem(KEY); return v === 'light' || v === 'dark' ? v : 'system'; } catch { return 'system'; }
  }
}
