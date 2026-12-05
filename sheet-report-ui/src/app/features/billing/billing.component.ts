import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { ActivatedRoute } from '@angular/router';
import { BillingService } from '../../core/billing/billing.service';
import { PricingComponent } from '../pricing/pricing.component';

@Component({
  selector: 'app-billing',
  standalone: true,
  imports: [DatePipe, PricingComponent],
  templateUrl: './billing.component.html',
  styleUrl: './billing.component.scss'
})
export class BillingComponent implements OnInit {
  private readonly billing = inject(BillingService);
  private readonly route = inject(ActivatedRoute);
  readonly usage = this.billing.usage;
  readonly percent = computed(() => {
    const u = this.usage();
    return u && u.limit ? Math.min(100, Math.round((u.used / u.limit) * 100)) : 0;
  });
  readonly paid = computed(() => (this.usage()?.plan ?? 'FREE') !== 'FREE');
  readonly banner = signal<'success' | 'cancelled' | ''>('');
  readonly error = signal('');
  readonly opening = signal(false);

  ngOnInit(): void {
    this.billing.refreshUsage();
    const result = this.route.snapshot.queryParamMap.get('checkout');
    if (result === 'success') {
      this.banner.set('success');
      // Stripe confirms the payment to us in the background, so the new plan may take a few seconds to appear.
      [2000, 5000, 10000].forEach(ms => setTimeout(() => this.billing.refreshUsage(), ms));
    } else if (result === 'cancelled') this.banner.set('cancelled');
  }

  manage(): void {
    if (this.opening()) return;
    this.opening.set(true);
    this.error.set('');
    this.billing.portal().subscribe({
      next: r => { window.location.href = r.url; },
      error: () => { this.opening.set(false); this.error.set('We could not open the billing portal. Please try again.'); }
    });
  }
}
