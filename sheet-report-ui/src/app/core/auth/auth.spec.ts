import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { API_URL } from '../api';
import { authGuard } from './auth.guard';
import { authInterceptor } from './auth.interceptor';
import { AuthService } from './auth.service';
import { installFakeStorage } from '../../testing-storage';

const b64 = (o: object) => btoa(JSON.stringify(o)).replace(/=+$/, '');
const tokenExpiringIn = (seconds: number) => `${b64({ alg: 'HS256' })}.${b64({ exp: Math.floor(Date.now() / 1000) + seconds })}.sig`;
const session = (token: string) => ({ token, userId: 'u', email: 'a@example.com', name: 'A', workspaceId: 'w' });

function setup(stored?: object) {
  installFakeStorage();
  if (stored) localStorage.setItem('sr.session', JSON.stringify(stored));
  TestBed.configureTestingModule({
    providers: [provideRouter([{ path: 'login', children: [] }, { path: 'verify-email', children: [] }, { path: 'upload', children: [] }]), provideHttpClient(withInterceptors([authInterceptor])), provideHttpClientTesting()]
  });
}

describe('auth', () => {
  it('starts signed out when nothing is stored, or when the stored token has expired', () => {
    setup();
    expect(TestBed.inject(AuthService).signedIn()).toBe(false);
    TestBed.resetTestingModule();
    setup(session(tokenExpiringIn(-60)));
    expect(TestBed.inject(AuthService).signedIn()).toBe(false);
  });

  it('restores a valid stored session', () => {
    setup(session(tokenExpiringIn(3600)));
    const auth = TestBed.inject(AuthService);
    expect(auth.signedIn()).toBe(true);
    expect(auth.workspaceId).toBe('w');
  });

  it('guard sends signed-out users to /login and remembers where they were going', () => {
    setup();
    const result = TestBed.runInInjectionContext(() => authGuard({} as never, { url: '/builder' } as never));
    expect(TestBed.inject(Router).serializeUrl(result as never)).toBe('/login?returnUrl=%2Fbuilder');
  });

  it('adds the token to API calls only', () => {
    const token = tokenExpiringIn(3600);
    setup(session(token));
    const http = TestBed.inject(HttpClient);
    const ctl = TestBed.inject(HttpTestingController);
    http.get(`${API_URL}/reports`).subscribe();
    http.get('https://elsewhere.example.com/x').subscribe();
    expect(ctl.expectOne(`${API_URL}/reports`).request.headers.get('Authorization')).toBe(`Bearer ${token}`);
    expect(ctl.expectOne('https://elsewhere.example.com/x').request.headers.has('Authorization')).toBe(false);
  });

  it('signs out, and wipes the held dataset, when the server rejects the token', () => {
    setup(session(tokenExpiringIn(3600)));
    sessionStorage.setItem('sr.dataset', '{"secret":"rows"}');
    const auth = TestBed.inject(AuthService);
    const http = TestBed.inject(HttpClient);
    const ctl = TestBed.inject(HttpTestingController);
    http.get(`${API_URL}/reports`).subscribe({ error: () => undefined });
    ctl.expectOne(`${API_URL}/reports`).flush({}, { status: 401, statusText: 'Unauthorized' });
    expect(auth.signedIn()).toBe(false);
    expect(localStorage.getItem('sr.session')).toBeNull();
    expect(sessionStorage.getItem('sr.dataset')).toBeNull();
  });

  it('a wrong password on the login call does not trigger a sign-out redirect loop', () => {
    setup(session(tokenExpiringIn(3600)));
    const auth = TestBed.inject(AuthService);
    const ctl = TestBed.inject(HttpTestingController);
    let failed = false;
    auth.login('a@example.com', 'bad').subscribe({ error: () => (failed = true) });
    ctl.expectOne(`${API_URL}/auth/login`).flush({}, { status: 401, statusText: 'Unauthorized' });
    expect(failed).toBe(true);
    expect(auth.signedIn()).toBe(true); // still holds the earlier session; only non-auth calls cause sign-out
  });

  it('a stale session does not bounce someone off a public page such as the verify link', async () => {
    setup(session(tokenExpiringIn(3600)));
    const router = TestBed.inject(Router);
    await router.navigateByUrl('/verify-email?token=abc');
    const auth = TestBed.inject(AuthService);
    TestBed.inject(HttpClient).get(`${API_URL}/auth/me`).subscribe({ error: () => undefined });
    TestBed.inject(HttpTestingController).expectOne(`${API_URL}/auth/me`).flush({}, { status: 401, statusText: 'Unauthorized' });
    expect(auth.signedIn()).toBe(false);
    expect(router.url.startsWith('/verify-email')).toBe(true); // stayed put

    // ...but on an app page the same 401 does send them to sign in.
    TestBed.resetTestingModule();
    setup(session(tokenExpiringIn(3600)));
    const router2 = TestBed.inject(Router);
    await router2.navigateByUrl('/upload');
    TestBed.inject(HttpClient).get(`${API_URL}/reports`).subscribe({ error: () => undefined });
    TestBed.inject(HttpTestingController).expectOne(`${API_URL}/reports`).flush({}, { status: 401, statusText: 'Unauthorized' });
    await new Promise(resolve => setTimeout(resolve, 20)); // let the redirect to /login settle
    expect(router2.url.startsWith('/login')).toBe(true);
  });
});
