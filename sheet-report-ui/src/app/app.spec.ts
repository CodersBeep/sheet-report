import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { App } from './app';
import { routes } from './app.routes';

describe('App', () => {
  beforeEach(async () => {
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
    page.querySelector<HTMLButtonElement>('.actions .btn-primary')!.click();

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
    expect(page.querySelector('.mapping-header strong')?.textContent).toBe('sales.csv');
    expect(page.querySelector('.mapping-header .stat-value')?.textContent).toBe('1');
    expect(page.querySelector('.mapping-table tbody tr')?.textContent).toContain('Revenue');
    expect(page.querySelector('.data-preview tbody tr')?.textContent).toContain('10');
    expect(page.querySelector('button[aria-label="Toggle measure"]')?.classList.contains('active')).toBe(true);
    http.verify();

    page.querySelector<HTMLButtonElement>('.mapping-footer .btn-secondary')!.click();
    await fixture.whenStable();
    expect(router.url).toBe('/upload');
  });
});
