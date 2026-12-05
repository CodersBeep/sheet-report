import { HttpErrorResponse, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, provideRouter } from '@angular/router';
import { API_URL } from '../../core/api';
import { apiError } from '../../core/api-error';
import { installFakeStorage } from '../../testing-storage';
import { ForgotPasswordComponent } from './forgot-password.component';
import { ResetPasswordComponent } from './reset-password.component';
import { VerifyEmailComponent } from './verify-email.component';

function setup<T>(component: new () => T, token: string | null) {
  installFakeStorage();
  TestBed.configureTestingModule({
    imports: [component as never],
    providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting(),
      { provide: ActivatedRoute, useValue: { snapshot: { queryParamMap: { get: () => token } } } }]
  });
  const fixture = TestBed.createComponent(component);
  const http = TestBed.inject(HttpTestingController);
  fixture.detectChanges();
  return { fixture, http, el: fixture.nativeElement as HTMLElement, cmp: fixture.componentInstance as T };
}

describe('apiError', () => {
  it('prefers the server reason and falls back sensibly', () => {
    expect(apiError(new HttpErrorResponse({ status: 400, error: { error: 'Use a longer password.' } }), 'x')).toBe('Use a longer password.');
    expect(apiError(new HttpErrorResponse({ status: 500, error: {} }), 'Something broke')).toBe('Something broke');
    expect(apiError(new HttpErrorResponse({ status: 0 }), 'x')).toContain('Could not reach the server');
    expect(apiError('weird', 'fallback')).toBe('fallback');
  });
});

describe('Forgot password', () => {
  it('asks for an email, then shows a neutral confirmation', () => {
    const { fixture, http, el, cmp } = setup(ForgotPasswordComponent, null);
    (cmp as ForgotPasswordComponent).email = 'a@example.com';
    (cmp as ForgotPasswordComponent).submit();
    const req = http.expectOne(`${API_URL}/auth/forgot-password`);
    expect(req.request.body).toEqual({ email: 'a@example.com' });
    req.flush({ message: 'ok' });
    fixture.detectChanges();
    expect(el.textContent).toContain('Check your email');
    expect(el.textContent).toContain('If an account exists');
  });

  it('does not call the server with an empty email', () => {
    const { fixture, http, el, cmp } = setup(ForgotPasswordComponent, null);
    (cmp as ForgotPasswordComponent).submit();
    fixture.detectChanges();
    http.expectNone(`${API_URL}/auth/forgot-password`);
    expect(el.querySelector('[role="alert"]')?.textContent).toContain('Enter your email');
  });
});

describe('Reset password', () => {
  it('checks the passwords match and are long enough before calling the server', () => {
    const { fixture, http, el, cmp } = setup(ResetPasswordComponent, 'tok');
    const c = cmp as ResetPasswordComponent;
    c.password = 'short'; c.confirm = 'short'; c.submit(); fixture.detectChanges();
    expect(el.querySelector('[role="alert"]')?.textContent).toContain('at least 10');
    c.password = 'a long enough one'; c.confirm = 'different one!!'; c.submit(); fixture.detectChanges();
    expect(el.querySelector('[role="alert"]')?.textContent).toContain('do not match');
    http.expectNone(`${API_URL}/auth/reset-password`);
  });

  it('sends the token and password, then confirms', () => {
    const { fixture, http, el, cmp } = setup(ResetPasswordComponent, 'tok');
    const c = cmp as ResetPasswordComponent;
    c.password = 'a long enough one'; c.confirm = 'a long enough one'; c.submit();
    const req = http.expectOne(`${API_URL}/auth/reset-password`);
    expect(req.request.body).toEqual({ token: 'tok', password: 'a long enough one' });
    req.flush({ message: 'ok' });
    fixture.detectChanges();
    expect(el.textContent).toContain('Password changed');
  });

  it('offers a new link when the old one has expired', () => {
    const { fixture, http, el, cmp } = setup(ResetPasswordComponent, 'old');
    const c = cmp as ResetPasswordComponent;
    c.password = 'a long enough one'; c.confirm = 'a long enough one'; c.submit();
    http.expectOne(`${API_URL}/auth/reset-password`).flush({ error: 'This link is invalid or has expired. Request a new reset email.' }, { status: 400, statusText: 'Bad Request' });
    fixture.detectChanges();
    expect(el.textContent).toContain('Request a new link');
  });

  it('explains a link with no token', () => {
    const { el } = setup(ResetPasswordComponent, null);
    expect(el.textContent).toContain('incomplete');
  });
});

describe('Verify email', () => {
  it('confirms a good link', () => {
    const { fixture, http, el } = setup(VerifyEmailComponent, 'good');
    http.expectOne(`${API_URL}/auth/verify-email`).flush({ message: 'ok' });
    fixture.detectChanges();
    expect(el.textContent).toContain('Email verified');
  });

  it('shows why a bad link failed', () => {
    const { fixture, http, el } = setup(VerifyEmailComponent, 'bad');
    http.expectOne(`${API_URL}/auth/verify-email`).flush({ error: 'This link is invalid or has expired.' }, { status: 400, statusText: 'Bad Request' });
    fixture.detectChanges();
    expect(el.textContent).toContain("couldn't verify");
    expect(el.textContent).toContain('invalid or has expired');
  });
});
