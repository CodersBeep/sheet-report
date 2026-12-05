import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { App } from './app';
import { installFakeStorage } from './testing-storage';
import { routes } from './app.routes';

/** A structurally valid, unsigned token expiring in an hour: the UI only reads its expiry; the server verifies it. */
function fakeSession() {
  const b64 = (o: object) => btoa(JSON.stringify(o)).replace(/=+$/, '');
  const token = `${b64({ alg: 'HS256' })}.${b64({ exp: Math.floor(Date.now() / 1000) + 3600 })}.sig`;
  return { token, userId: 'u1', email: 'test@example.com', name: 'Test', workspaceId: 'w1' };
}

describe('App', () => {
  beforeEach(async () => {
    installFakeStorage();
    localStorage.setItem('sr.session', JSON.stringify(fakeSession()));
    await TestBed.configureTestingModule({
      imports: [App],
      providers: [provideRouter(routes), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
  });

  it('should create the app', () => {
    const fixture = TestBed.createComponent(App);
    const app = fixture.componentInstance;
    expect(app).toBeTruthy();
  });

  it('opens Mapping with the uploaded file details and inferred column roles', async () => {
    const fixture = TestBed.createComponent(App);
    const router = TestBed.inject(Router);
    const http = TestBed.inject(HttpTestingController);
    const page = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    await router.navigateByUrl('/upload');
    fixture.detectChanges();

    const file = new File(['Revenue\n10\n'], 'sales.csv', { type: 'text/csv' });
    const input = page.querySelector<HTMLInputElement>('input[type="file"]')!;
    Object.defineProperty(input, 'files', { value: [file] });
    input.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    page.querySelector<HTMLButtonElement>('.actions .btn.primary')!.click();

    const table = { headers: ['Revenue'], rows: [{ Revenue: 10 }] };
    http.expectOne(request => request.url.endsWith('/datasets/upload')).flush({
      ...table,
      fileName: file.name,
      totalRows: 1,
      totalColumns: 1
    });
    const profiling = http.expectOne('http://localhost:8080/api/profiling/analyze');
    expect(profiling.request.body).toEqual(table);
    profiling.flush([{
      columnName: 'Revenue',
      dataType: 'NUMBER',
      missingCount: 0,
      duplicateCount: 0,
      dimension: false,
      measure: true,
      suggestedBusinessMeaning: 'Revenue / Sales'
    }]);

    await fixture.whenStable();
    fixture.detectChanges();
    expect(router.url).toBe('/mapping');
    expect(page.querySelector('.page-head strong')?.textContent).toBe('sales.csv');
    expect(page.querySelector('.stats dd')?.textContent).toBe('1');
    expect(page.querySelector('tbody tr')?.textContent).toContain('Revenue');
    expect(page.querySelector('table.preview tbody tr')?.textContent).toContain('10');
    expect(page.querySelector('.seg.small button.on')?.textContent?.trim()).toBe('Value');
    // The header's "reports used" chip fetches usage whenever someone is signed in.
    http.match(r => r.url.endsWith('/billing/usage')).forEach(r =>
      r.flush({ plan: 'FREE', planLabel: 'Free', used: 0, limit: 3, watermark: true, resetsOn: '2027-01-01' }));
    http.match(r => r.url.endsWith('/auth/me')).forEach(r => r.flush({ emailVerified: true }));
    http.verify();

    page.querySelector<HTMLElement>('.bar a.btn')!.click();
    await fixture.whenStable();
    expect(router.url).toBe('/upload');
  });
});
