import { Component, computed, effect, inject, signal } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { apiError } from './core/api-error';
import { AuthService } from './core/auth/auth.service';
import { BillingService } from './core/billing/billing.service';
import { ThemeChoice, ThemeService } from './core/services/theme.service';
import { WorkflowStore } from './core/services/workflow.store';

interface Step { label: string; path: string; query?: Record<string, string>; done: boolean; locked: boolean; hint: string; }

@Component({
  selector: 'app-root',
  imports: [RouterOutlet, RouterLink, RouterLinkActive],
  templateUrl: './app.html',
  styleUrl: './app.scss',
  host: { '(document:keydown.escape)': 'menuOpen.set(false)', '(document:click)': 'closeOnOutside($event)' }
})
export class App {
  protected readonly auth = inject(AuthService);
  protected readonly billing = inject(BillingService);
  protected readonly theme = inject(ThemeService);
  private readonly store = inject(WorkflowStore);

  protected readonly menuOpen = signal(false);
  protected readonly resendState = signal<'idle' | 'sending' | 'sent'>('idle');
  protected readonly resendError = signal('');
  protected readonly themes: { id: ThemeChoice; label: string }[] = [
    { id: 'system', label: 'System' }, { id: 'light', label: 'Light' }, { id: 'dark', label: 'Dark' }
  ];

  /** Steps unlock as you go: each needs the one before it, so nobody lands on an empty page. */
  protected readonly steps = computed<Step[]>(() => {
    const report = this.store.lastReportId();
    return [
      { label: 'Upload', path: '/upload', done: this.store.hasDataset(), locked: false, hint: '' },
      { label: 'Map columns', path: '/mapping', done: this.store.hasMappings(), locked: !this.store.hasDataset(), hint: 'Upload a file first' },
      { label: 'Build', path: '/builder', done: !!report, locked: !this.store.hasMappings(), hint: 'Confirm your column mapping first' },
      { label: 'Preview', path: '/preview', query: report ? { id: report } : undefined, done: false, locked: !report, hint: 'Generate a report first' }
    ];
  });

  protected readonly initial = computed(() => (this.auth.session()?.name || this.auth.session()?.email || '?').charAt(0).toUpperCase());

  constructor() {
    // Keep the "reports used" chip current whenever someone is signed in.
    effect(() => { if (this.auth.signedIn()) { this.billing.refreshUsage(); this.auth.refresh(); } else this.billing.clear(); });
  }

  protected closeOnOutside(e: Event): void {
    if (this.menuOpen() && !(e.target as HTMLElement).closest('.account-menu')) this.menuOpen.set(false);
  }

  protected cycleTheme(): void {
    const order: ThemeChoice[] = ['system', 'light', 'dark'];
    this.theme.set(order[(order.indexOf(this.theme.choice()) + 1) % order.length]);
  }

  protected resend(): void {
    this.resendState.set('sending');
    this.resendError.set('');
    this.auth.resendVerification().subscribe({
      next: () => this.resendState.set('sent'),
      error: e => { this.resendState.set('idle'); this.resendError.set(apiError(e, 'Could not send the email.')); }
    });
  }

  protected signOut(): void { this.menuOpen.set(false); this.auth.logout(); }
}
