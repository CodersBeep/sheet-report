import { Component, OnInit, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { apiError } from '../../core/api-error';

@Component({
  selector: 'app-verify-email',
  standalone: true,
  imports: [RouterLink],
  template: `
    <div class="auth-card card" aria-live="polite">
      @switch (state()) {
        @case ('working') { <h2>Verifying your email…</h2><p class="muted">One moment.</p> }
        @case ('ok') {
          <h2>Email verified</h2>
          <p class="muted">Thanks! You can create reports now.</p>
          <a [routerLink]="auth.signedIn() ? '/upload' : '/login'" class="btn primary">{{ auth.signedIn() ? 'Start a report' : 'Sign in' }}</a>
        }
        @default {
          <h2>We couldn't verify that link</h2>
          <p class="muted">{{ message() }}</p>
          @if (auth.signedIn()) {
            <button type="button" class="btn primary" [disabled]="resent()" (click)="resend()">{{ resent() ? 'New link sent' : 'Send a new link' }}</button>
          } @else { <a routerLink="/login" class="btn primary">Sign in to request a new link</a> }
        }
      }
    </div>`,
  styleUrl: './recovery.scss'
})
export class VerifyEmailComponent implements OnInit {
  protected readonly auth = inject(AuthService);
  private readonly route = inject(ActivatedRoute);
  readonly state = signal<'working' | 'ok' | 'failed'>('working');
  readonly message = signal('');
  readonly resent = signal(false);

  ngOnInit(): void {
    const token = this.route.snapshot.queryParamMap.get('token');
    if (!token) { this.state.set('failed'); this.message.set('This link is incomplete. Open it again from your email.'); return; }
    this.auth.verifyEmail(token).subscribe({
      next: () => { this.state.set('ok'); if (this.auth.signedIn()) this.auth.refresh(); },
      error: e => { this.state.set('failed'); this.message.set(apiError(e, 'This link is invalid or has expired.')); }
    });
  }

  resend(): void {
    this.auth.resendVerification().subscribe({
      next: () => this.resent.set(true),
      error: e => this.message.set(apiError(e, 'Could not send a new link.'))
    });
  }
}
