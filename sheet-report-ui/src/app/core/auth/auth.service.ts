import { Injectable, computed, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Router } from '@angular/router';
import { Observable, tap } from 'rxjs';
import { API_URL } from '../api';
import { WorkflowStore } from '../services/workflow.store';

export interface Session { token: string; userId: string; email: string; name: string; workspaceId: string; emailVerified?: boolean; }

const KEY = 'sr.session';

/** Holds the signed-in session. The token lives in localStorage so a reload keeps you signed in; it expires after 12 hours. */
@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly router = inject(Router);
  private readonly store = inject(WorkflowStore);

  private readonly _session = signal<Session | null>(this.load());
  readonly session = this._session.asReadonly();
  readonly signedIn = computed(() => this._session() !== null);

  get workspaceId(): string { return this._session()?.workspaceId ?? ''; }
  get token(): string | null { return this._session()?.token ?? null; }

  login(email: string, password: string): Observable<Session> {
    return this.http.post<Session>(`${API_URL}/auth/login`, { email, password }).pipe(tap(s => this.set(s)));
  }

  register(email: string, name: string, password: string): Observable<Session> {
    return this.http.post<Session>(`${API_URL}/auth/register`, { email, name, password }).pipe(tap(s => this.set(s)));
  }

  /** Re-reads whether the email is verified (it changes in another tab or on another device). */
  refresh(): void {
    this.http.get<{ emailVerified: boolean }>(`${API_URL}/auth/me`).subscribe({
      next: me => { const s = this._session(); if (s && s.emailVerified !== me.emailVerified) this.set({ ...s, emailVerified: me.emailVerified }); },
      error: () => undefined // a rejected token is handled by the interceptor
    });
  }

  verifyEmail(token: string): Observable<{ message: string }> { return this.http.post<{ message: string }>(`${API_URL}/auth/verify-email`, { token }); }
  resendVerification(): Observable<{ message: string }> { return this.http.post<{ message: string }>(`${API_URL}/auth/resend-verification`, {}); }
  forgotPassword(email: string): Observable<{ message: string }> { return this.http.post<{ message: string }>(`${API_URL}/auth/forgot-password`, { email }); }
  resetPassword(token: string, password: string): Observable<{ message: string }> { return this.http.post<{ message: string }>(`${API_URL}/auth/reset-password`, { token, password }); }

  /** Pages that work without signing in. A stale session must not bounce people away from them. */
  onPublicPage(): boolean {
    const path = this.router.url.split(/[?#]/)[0];
    return ['/', '/login', '/forgot-password', '/reset-password', '/verify-email', '/terms', '/privacy'].includes(path);
  }

  /** Signs out and clears any dataset still held in this browser tab. */
  logout(redirect = true): void {
    this._session.set(null);
    localStorage.removeItem(KEY);
    this.store.clear();
    if (redirect) void this.router.navigate(['/login']);
  }

  private set(s: Session): void {
    this._session.set(s);
    localStorage.setItem(KEY, JSON.stringify(s));
  }

  private load(): Session | null {
    try {
      const s = JSON.parse(localStorage.getItem(KEY) ?? 'null') as Session | null;
      if (!s?.token || this.expired(s.token)) { localStorage.removeItem(KEY); return null; }
      return s;
    } catch { return null; }
  }

  private expired(token: string): boolean {
    try {
      const exp = JSON.parse(atob(token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/'))).exp as number;
      return !exp || exp * 1000 <= Date.now() + 30_000;
    } catch { return true; }
  }
}
