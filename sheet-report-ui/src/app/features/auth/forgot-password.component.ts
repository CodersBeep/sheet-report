import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { apiError } from '../../core/api-error';

@Component({
  selector: 'app-forgot-password',
  standalone: true,
  imports: [FormsModule, RouterLink],
  template: `
    <div class="auth-card card">
      @if (sent()) {
        <h2>Check your email</h2>
        <p class="muted">If an account exists for <strong>{{ email }}</strong>, we've sent a link to reset the password. It works once and expires in 1 hour.</p>
        <p class="muted small">Nothing yet? Check spam, or <button type="button" class="link" (click)="sent.set(false)">try again</button>.</p>
        <a routerLink="/login" class="btn">Back to sign in</a>
      } @else {
        <h2>Reset your password</h2>
        <p class="muted">Enter your account email and we'll send you a link to choose a new password.</p>
        <form (ngSubmit)="submit()">
          @if (error()) { <p class="alert" role="alert">{{ error() }}</p> }
          <label class="field" for="forgot-email">Email
            <input id="forgot-email" name="email" type="email" [(ngModel)]="email" autocomplete="email" required />
          </label>
          <button class="btn primary" type="submit" [disabled]="busy()">{{ busy() ? 'Sending…' : 'Send reset link' }}</button>
          <a routerLink="/login" class="back">Back to sign in</a>
        </form>
      }
    </div>`,
  styleUrl: './recovery.scss'
})
export class ForgotPasswordComponent {
  private readonly auth = inject(AuthService);
  readonly busy = signal(false);
  readonly sent = signal(false);
  readonly error = signal('');
  email = '';

  submit(): void {
    if (this.busy()) return;
    if (!this.email.trim()) { this.error.set('Enter your email address.'); return; }
    this.busy.set(true);
    this.error.set('');
    this.auth.forgotPassword(this.email.trim()).subscribe({
      next: () => { this.busy.set(false); this.sent.set(true); },
      error: e => { this.busy.set(false); this.error.set(apiError(e, 'Something went wrong. Please try again.')); }
    });
  }
}
