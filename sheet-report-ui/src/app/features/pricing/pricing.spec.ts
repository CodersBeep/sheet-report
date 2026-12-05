import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { API_URL } from '../../core/api';
import { installFakeStorage } from '../../testing-storage';
import { PricingComponent } from './pricing.component';

const PLANS = {
  billingEnabled: true,
  plans: [
    { id: 'FREE', label: 'Free', priceCentsPerMonth: 0, reportsPerMonth: 3, watermark: true },
    { id: 'PRO', label: 'Pro', priceCentsPerMonth: 900, reportsPerMonth: 50, watermark: false },
    { id: 'BUSINESS', label: 'Business', priceCentsPerMonth: 2900, reportsPerMonth: 250, watermark: false }
  ]
};

function signedInSession() {
  const b64 = (o: object) => btoa(JSON.stringify(o)).replace(/=+$/, '');
  const token = `${b64({ alg: 'HS256' })}.${b64({ exp: Math.floor(Date.now() / 1000) + 3600 })}.sig`;
  localStorage.setItem('sr.session', JSON.stringify({ token, userId: 'u', email: 'a@example.com', name: 'A', workspaceId: 'w' }));
}

function setup(signedIn: boolean) {
  installFakeStorage();
  if (signedIn) signedInSession();
  TestBed.configureTestingModule({ imports: [PricingComponent], providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] });
  const fixture = TestBed.createComponent(PricingComponent);
  const http = TestBed.inject(HttpTestingController);
  fixture.detectChanges();
  http.expectOne(`${API_URL}/billing/plans`).flush(PLANS);
  if (signedIn) http.expectOne(`${API_URL}/billing/usage`).flush({ plan: 'FREE', planLabel: 'Free', used: 1, limit: 3, watermark: true, resetsOn: '2027-01-01' });
  fixture.detectChanges();
  return { fixture, http, el: fixture.nativeElement as HTMLElement };
}

describe('Pricing', () => {
  it('shows the server-defined plans in US dollars and highlights Pro', () => {
    const { el } = setup(false);
    const text = el.textContent ?? '';
    expect(text).toContain('$0');
    expect(text).toContain('$9');
    expect(text).toContain('$29');
    expect(el.querySelector('.plan.featured h3')?.textContent).toBe('Pro');
  });

  it('sends visitors who are signed out to sign up', async () => {
    const { el } = setup(false);
    const router = TestBed.inject(Router);
    const spy = vi.spyOn(router, 'navigate').mockResolvedValue(true);
    el.querySelectorAll<HTMLButtonElement>('.plan button')[1].click();
    expect(spy).toHaveBeenCalledWith(['/login'], { queryParams: { mode: 'register' } });
  });

  it('marks the current plan and starts checkout for an upgrade', () => {
    const { el, http } = setup(true);
    expect(el.querySelector('.plan.current h3')?.textContent).toBe('Free');
    expect(el.querySelectorAll<HTMLButtonElement>('.plan button')[0].disabled).toBe(true);
    el.querySelectorAll<HTMLButtonElement>('.plan button')[1].click();
    const req = http.expectOne(`${API_URL}/billing/checkout`);
    expect(req.request.body).toEqual({ plan: 'PRO' });
    req.flush({}, { status: 503, statusText: 'Service Unavailable' });
  });

  it('explains that paid plans are not open when billing is not set up', () => {
    const { el, http, fixture } = setup(true);
    el.querySelectorAll<HTMLButtonElement>('.plan button')[2].click();
    http.expectOne(`${API_URL}/billing/checkout`).flush({}, { status: 503, statusText: 'Service Unavailable' });
    fixture.detectChanges();
    expect(el.querySelector('[role="alert"]')?.textContent).toContain('not open yet');
  });
});
