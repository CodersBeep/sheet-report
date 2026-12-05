import { Component } from '@angular/core';
import { effect, inject } from '@angular/core';
import { BillingService } from './core/billing/billing.service';
import { AuthService } from './core/auth/auth.service';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';

@Component({
  selector: 'app-root',
  imports: [RouterOutlet, RouterLink, RouterLinkActive],
  templateUrl: './app.html',
  styleUrl: './app.scss'
})
export class App {
  protected readonly auth = inject(AuthService);
  protected readonly billing = inject(BillingService);

  constructor() {
    // Keep the "reports used" chip current whenever someone is signed in.
    effect(() => { if (this.auth.signedIn()) this.billing.refreshUsage(); else this.billing.clear(); });
  }

  protected readonly steps = [
    { path: '/upload', label: 'Upload' },
    { path: '/mapping', label: 'Map columns' },
    { path: '/builder', label: 'Build' },
    { path: '/preview', label: 'Preview' }
  ];
}
