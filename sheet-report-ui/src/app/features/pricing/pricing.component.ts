import { Component, OnInit, computed, inject, input, signal } from '@angular/core';
import { CurrencyPipe } from '@angular/common';
import { Router } from '@angular/router';
import { HttpErrorResponse } from '@angular/common/http';
import { AuthService } from '../../core/auth/auth.service';
import { BillingService, PlanId, PlanInfo } from '../../core/billing/billing.service';

const PERKS: Record<PlanId, string[]> = {
  FREE: ['KPIs, charts and a plain-English summary', 'Upload CSV and Excel files', 'PDF export with a small footer'],
  PRO: ['Everything in Free', 'PDF exports with no footer', 'Reuse saved templates every month'],
  BUSINESS: ['Everything in Pro', 'Room for a whole client roster', 'Built for agencies and bookkeepers']
};

@Component({
  selector: 'app-pricing',
  standalone: true,
  imports: [CurrencyPipe],
  templateUrl: './pricing.component.html',
  styleUrl: './pricing.component.scss'
})
export class PricingComponent implements OnInit {
  private readonly billing = inject(BillingService);
  private readonly router = inject(Router);
  protected readonly auth = inject(AuthService);

  readonly plans = signal<PlanInfo[]>([]);
  readonly billingEnabled = signal(true);
  readonly loadFailed = signal(false);
  readonly busy = signal<PlanId | null>(null);
  readonly message = signal('');
  readonly currentPlan = computed(() => this.billing.usage()?.plan ?? null);
  /** Pro is the plan we point most people to. */
  readonly highlight: PlanId = 'PRO';

  perks(id: PlanId): string[] { return PERKS[id]; }

  ngOnInit(): void {
    this.billing.plans().subscribe({
      next: r => { this.plans.set(r.plans); this.billingEnabled.set(r.billingEnabled); },
      error: () => this.loadFailed.set(true)
    });
    if (this.auth.signedIn()) this.billing.refreshUsage();
  }

  choose(plan: PlanInfo): void {
    this.message.set('');
    if (!this.auth.signedIn()) {
      void this.router.navigate(['/login'], { queryParams: { mode: 'register' } });
      return;
    }
    if (plan.id === 'FREE' || this.busy()) { if (plan.id === 'FREE') void this.router.navigate(['/upload']); return; }
    this.busy.set(plan.id);
    this.billing.checkout(plan.id).subscribe({
      next: r => { window.location.href = r.url; },
      error: (e: unknown) => {
        this.busy.set(null);
        const status = e instanceof HttpErrorResponse ? e.status : 0;
        this.message.set(status === 503
          ? 'Paid plans are not open yet. Check back soon.'
          : 'We could not start checkout. Please try again.');
      }
    });
  }
}
