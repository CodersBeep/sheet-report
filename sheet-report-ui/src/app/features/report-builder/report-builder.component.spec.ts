import { provideHttpClient } from '@angular/common/http';
import { DataType } from '../../shared/models/dataset.models';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { API_URL } from '../../core/api';
import { ColumnMapping } from '../../shared/models/mapping.models';
import { installFakeStorage } from '../../testing-storage';
import { ReportBuilderComponent } from './report-builder.component';

const map = (columnName: string, dataType: DataType, businessMeaning: string, kind: 'dim' | 'measure'): ColumnMapping =>
  ({ columnName, dataType, businessMeaning, missingCount: 0, duplicateCount: 0, isDimension: kind === 'dim', isMeasure: kind === 'measure', userModified: false });

const MAPPINGS = [
  map('Invoice Date', DataType.DATE, 'Transaction Date', 'dim'),
  map('Client', DataType.TEXT, 'Customer ID / Name', 'dim'),
  map('Amount', DataType.CURRENCY, 'Revenue / Sales', 'measure'),
  map('Hours', DataType.NUMBER, 'Quantity / Volume', 'measure')
];
const TEMPLATES = [
  { id: 'overview', name: 'Overview', description: 'A quick look' },
  { id: 'monthly-pnl', name: 'Monthly P&L', description: 'Profit by month' },
  { id: 'sales-breakdown', name: 'Sales breakdown', description: 'Who buys what' }
];

function setup(mappings: ColumnMapping[] = MAPPINGS) {
  installFakeStorage();
  sessionStorage.setItem('sr.mappings', JSON.stringify(mappings));
  TestBed.configureTestingModule({ imports: [ReportBuilderComponent], providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] });
  const fixture = TestBed.createComponent(ReportBuilderComponent);
  const http = TestBed.inject(HttpTestingController);
  fixture.detectChanges();
  http.expectOne(`${API_URL}/reports/templates`).flush(TEMPLATES);
  fixture.detectChanges();
  return { fixture, http, cmp: fixture.componentInstance, el: fixture.nativeElement as HTMLElement };
}

describe('Report builder', () => {
  it('prefills the reporting period with the first date column', () => {
    const { cmp } = setup();
    expect(cmp.spec().periodColumn).toBe('Invoice Date');
    expect(cmp.spec().granularity).toBe('MONTH');
  });

  it('builds the suggest payload from the mappings', () => {
    const { cmp } = setup();
    expect(cmp.suggestColumns()).toEqual([
      { columnName: 'Invoice Date', dataType: DataType.DATE, role: 'CATEGORY', businessMeaning: 'Transaction Date' },
      { columnName: 'Client', dataType: DataType.TEXT, role: 'CATEGORY', businessMeaning: 'Customer ID / Name' },
      { columnName: 'Amount', dataType: DataType.CURRENCY, role: 'VALUE', businessMeaning: 'Revenue / Sales' },
      { columnName: 'Hours', dataType: DataType.NUMBER, role: 'VALUE', businessMeaning: 'Quantity / Volume' }
    ]);
  });

  it('applies a successful suggestion', () => {
    const { cmp, http, fixture } = setup();
    cmp.suggest('overview');
    const req = http.expectOne(`${API_URL}/reports/suggest`);
    expect(req.request.body.templateId).toBe('overview');
    req.flush({ title: 'Suggested', theme: 'default', periodColumn: 'Invoice Date', granularity: 'QUARTER',
      sections: [{ type: 'notes', title: 'Notes', text: '' }] });
    fixture.detectChanges();
    expect(cmp.spec().title).toBe('Suggested');
    expect(cmp.spec().granularity).toBe('QUARTER');
    expect(cmp.spec().sections.length).toBe(1);
    expect(cmp.spec().sections[0].dataPoints).toEqual([]);
  });

  it('falls back to a local layout and says so when suggestions fail', () => {
    const { cmp, http, fixture, el } = setup();
    cmp.suggest('overview');
    http.expectOne(`${API_URL}/reports/suggest`).flush('no', { status: 500, statusText: 'Server Error' });
    fixture.detectChanges();
    expect(cmp.spec().sections.map(s => s.type)).toEqual(['kpi', 'chart', 'summary']);
    expect(el.textContent).toContain('Couldn\'t load suggestions, so we used a basic layout.');
  });

  it('shows template cards and "Use this layout" suggests with that id', () => {
    const { http, fixture, el } = setup();
    const buttons = Array.from(el.querySelectorAll<HTMLButtonElement>('.tpl-card button'));
    expect(buttons.length).toBe(3);
    expect(el.textContent).toContain('Monthly P&L');
    buttons[1].click();
    fixture.detectChanges();
    const req = http.expectOne(`${API_URL}/reports/suggest`);
    expect(req.request.body.templateId).toBe('monthly-pnl');
  });

  it('gives new charts a line type for the period and a bar type for a category', () => {
    const { cmp } = setup();
    cmp.addSection('chart');
    const byPeriod = cmp.spec().sections[0];
    expect(byPeriod.groupBy).toBe('Invoice Date');
    expect(byPeriod.chartType).toBe('line');
    expect(byPeriod.measures).toEqual(['Amount']);
    cmp.setPeriodColumn('');
    cmp.addSection('chart');
    const byCategory = cmp.spec().sections[1];
    expect(byCategory.groupBy).toBe('Client');
    expect(byCategory.chartType).toBe('bar');
    expect(byCategory.topN).toBe(8);
    cmp.setGroupBy(0, 'Client');
    expect(cmp.spec().sections[0].chartType).toBe('bar');
  });

  it('adds a table with a top 10 default', () => {
    const { cmp } = setup();
    cmp.setPeriodColumn('');
    cmp.addSection('table');
    expect(cmp.spec().sections[0]).toMatchObject({ type: 'table', groupBy: 'Client', topN: 10, aggregation: 'SUM' });
  });

  it('refuses a value of the other unit family and shows the message', () => {
    const { cmp, fixture, el } = setup();
    cmp.addSection('chart');
    cmp.toggleMeasure(0, 'Hours');
    fixture.detectChanges();
    expect(cmp.spec().sections[0].measures).toEqual(['Amount']);
    expect(el.textContent).toContain('Amounts and other numbers go in separate charts.');
  });

  it('counts notes and refuses input beyond 5,000 characters', () => {
    const { cmp, fixture, el } = setup();
    cmp.addSection('notes');
    cmp.setNotes(0, 'x'.repeat(6000));
    fixture.detectChanges();
    expect(cmp.spec().sections[0].text?.length).toBe(5000);
    expect(el.querySelector('.counter')?.textContent?.trim()).toBe('5,000 / 5,000');
    cmp.setNotes(0, 'Hello');
    fixture.detectChanges();
    expect(el.querySelector('.counter')?.textContent?.trim()).toBe('5 / 5,000');
    expect(el.querySelector('textarea')?.getAttribute('maxlength')).toBe('5000');
  });

  it('disables the compare checkbox without a reporting period', () => {
    const { cmp, fixture, el } = setup();
    cmp.addSection('kpi');
    fixture.detectChanges();
    const box = () => el.querySelector<HTMLInputElement>('.check input')!;
    expect(box().disabled).toBe(false);
    cmp.setPeriodColumn('');
    fixture.detectChanges();
    expect(box().disabled).toBe(true);
    expect(el.textContent).toContain('Choose a reporting period above');
  });
});
