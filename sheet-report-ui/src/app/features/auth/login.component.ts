import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { apiError } from '../../core/api-error';
import { AuthService } from '../../core/auth/auth.service';

@Component({
  selector: 'app-login',
  standalone: true,
  imports: [FormsModule, RouterLink],
  templateUrl: './login.component.html',
  styleUrl: './login.component.scss'
})
export class LoginComponent {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);

  readonly mode = signal<'login' | 'register'>(this.route.snapshot.queryParamMap.get('mode') === 'register' ? 'register' : 'login');
  readonly busy = signal(false);
  readonly error = signal('');
  email = '';
  name = '';
  password = '';

  switchMode(): void { this.mode.update(m => (m === 'login' ? 'register' : 'login')); this.error.set(''); }

  submit(): void {
    if (this.busy()) return;
    this.error.set('');
    if (!this.email.trim() || !this.password) { this.error.set('Enter your email and password.'); return; }
    if (this.mode() === 'register' && this.password.length < 10) { this.error.set('Use a password of at least 10 characters.'); return; }
    this.busy.set(true);
    const call = this.mode() === 'login'
      ? this.auth.login(this.email, this.password)
      : this.auth.register(this.email, this.name, this.password);
    call.subscribe({
      next: () => {
        this.busy.set(false);
        const returnUrl = this.route.snapshot.queryParamMap.get('returnUrl');
        void this.router.navigateByUrl(returnUrl && returnUrl.startsWith('/') && !returnUrl.startsWith('//') ? returnUrl : '/upload');
      },
      error: (e: unknown) => {
        this.busy.set(false);
        this.error.set(apiError(e, 'Something went wrong. Please try again.'));
      }
    });
  }
}
