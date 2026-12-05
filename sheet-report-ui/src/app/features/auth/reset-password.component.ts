import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { apiError } from '../../core/api-error';

@Component({
  selector: 'app-reset-password',
  standalone: true,
  imports: [FormsModule, RouterLink],
  template: `
    <div class="auth-card card">
      @if (done()) {
        <h2>Password changed</h2>
        <p class="muted">You've been signed out everywhere. Sign in with your new password.</p>
        <a routerLink="/login" class="btn primary">Sign in</a>
      } @else if (!token) {
        <h2>This link is incomplete</h2>
        <p class="muted">Open the link from your email again, or request a new one.</p>
        <a routerLink="/forgot-password" class="btn primary">Request a new link</a>
      } @else {
        <h2>Choose a new password</h2>
        <form (ngSubmit)="submit()">
          @if (error()) { <p class="alert" role="alert">{{ error() }} @if (expired()) { <a routerLink="/forgot-password">Request a new link</a> }</p> }
          <label class="field" for="new-password">New password
            <input id="new-password" name="password" type="password" [(ngModel)]="password" autocomplete="new-password" required />
            <small>At least 10 characters.</small>
          </label>
          <label class="field" for="confirm-password">Confirm new password
            <input id="confirm-password" name="confirm" type="password" [(ngModel)]="confirm" autocomplete="new-password" required />
          </label>
          <button class="btn primary" type="submit" [disabled]="busy()">{{ busy() ? 'Saving…' : 'Change password' }}</button>
        </form>
      }
    </div>`,
  styleUrl: './recovery.scss'
})
export class ResetPasswordComponent {
  private readonly auth = inject(AuthService);
  readonly token = inject(ActivatedRoute).snapshot.queryParamMap.get('token') ?? '';
  readonly busy = signal(false);
  readonly done = signal(false);
  readonly error = signal('');
  readonly expired = signal(false);
  password = '';
  confirm = '';

  submit(): void {
    if (this.busy()) return;
    this.expired.set(false);
    if (this.password.length < 10) { this.error.set('Use a password of at least 10 characters.'); return; }
    if (this.password !== this.confirm) { this.error.set('The two passwords do not match.'); return; }
    this.busy.set(true);
    this.error.set('');
    this.auth.resetPassword(this.token, this.password).subscribe({
      next: () => { this.busy.set(false); this.done.set(true); this.auth.logout(false); },
      error: e => {
        this.busy.set(false);
        const msg = apiError(e, 'Something went wrong. Please try again.');
        this.expired.set(/invalid or has expired/i.test(msg));
        this.error.set(msg);
      }
    });
  }
}
