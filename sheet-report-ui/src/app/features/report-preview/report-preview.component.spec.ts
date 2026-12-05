import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { NO_ERRORS_SCHEMA } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, provideRouter } from '@angular/router';
import { installFakeStorage } from '../../testing-storage';
import { EchartDirective } from '../../shared/echart.directive';
import { formatComparison, formatIsoDate, formatPeriod } from '../../shared/format';
import { ReportSection, ReportSpecification } from '../../shared/models/report.models';
import { ReportPreviewComponent } from './report-preview.component';

const longLabel = 'A very long customer name that will not fit on the axis';

const sections: ReportSection[] = [
  {
    type: 'kpi', title: 'Month over month', dataPoints: [], compare: true,
    currentPeriodLabel: 'Aug 2026', previousPeriodLabel: 'Jul 2026',
    metrics: [
      { name: 'Revenue', value: 112000, unit: 'USD', previousValue: 99725, change: 12.3, changeUnit: '%' },
      { name: 'Expenses', value: 40000, unit: 'USD', previousValue: 41700, change: -4.1, changeUnit: '%' },
      { name: 'Profit', value: 72000, unit: 'USD', previousValue: 72000, change: 0, changeUnit: '%' },
      { name: 'Margin', value: 64.3, unit: '%', previousValue: 63.1, change: 1.2, changeUnit: 'pts' },
      { name: 'Orders', value: 50, unit: '', previousValue: 0, change: null }
    ]
  },
  {
    type: 'chart', title: 'By customer', dataPoints: [], chartType: 'bar', groupBy: 'Customer',
    labels: [longLabel, 'Beta'], series: [{ name: 'Amount', values: [9000, 1234.5] }]
  },
  {
    type: 'chart', title: 'By month', dataPoints: [], chartType: 'line', groupBy: 'Date',
    labels: ['Jan 2026', 'Feb 2026', 'Mar 2026'], series: [{ name: 'Amount', values: [100, null, 300] }, { name: 'Cost', values: [10, 20, 30] }]
  },
  {
    type: 'chart', title: 'Many series', dataPoints: [], groupBy: 'Customer',
    labels: ['A', 'B'], series: ['S1', 'S2', 'S3', 'S4'].map((name, i) => ({ name, values: [i, i + 1] }))
  },
  {
    type: 'chart', title: 'Legacy', dataPoints: ['Month', 'Sales'], chartType: 'bar',
    labels: ['Jan', 'Feb'], series: [{ name: 'Sales', values: [1, 2] }]
  },
  {
    type: 'table', title: 'Totals table', dataPoints: [], groupBy: 'Region',
    labels: ['East', 'West'], series: [{ name: 'Amount', values: [1200000, 345.5] }], totals: [1200345.5]
  },
  { type: 'summary', title: 'Summary', dataPoints: [], text: 'First paragraph.\n\nSecond paragraph.' },
  { type: 'notes', title: 'Notes', dataPoints: [], text: 'Line one <b>x</b>\nLine two' }
];

const spec: ReportSpecification = {
  title: 'Q3 report', theme: 'default', currency: 'USD', periodColumn: 'Date', granularity: 'MONTH',
  periodStart: '2026-01-04', periodEnd: '2026-08-20', sections
};

function render(value: ReportSpecification = spec) {
  TestBed.resetTestingModule();
  installFakeStorage();
  TestBed.configureTestingModule({
    imports: [ReportPreviewComponent],
    providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting(),
      { provide: ActivatedRoute, useValue: { snapshot: { queryParamMap: { get: () => null } } } }]
  });
  // jsdom has no canvas; charts are checked through chartOption() instead.
  TestBed.overrideComponent(ReportPreviewComponent, { remove: { imports: [EchartDirective] }, add: { schemas: [NO_ERRORS_SCHEMA] } });
  const fixture = TestBed.createComponent(ReportPreviewComponent);
  fixture.componentInstance.spec = value;
  fixture.detectChanges();
  return { fixture, el: fixture.nativeElement as HTMLElement, cmp: fixture.componentInstance };
}

const text = (el: Element) => (el.textContent ?? '').replace(/\s+/g, ' ').trim();
const section = (el: HTMLElement, title: string) =>
  [...el.querySelectorAll('section')].find(s => s.querySelector('h3')?.textContent === title) as HTMLElement;

describe('date and comparison formatting', () => {
  it('formats ISO dates without time zone shifts', () => {
    expect(formatIsoDate('2026-01-04')).toBe('Jan 4, 2026');
    expect(formatIsoDate('2026-12-31')).toBe('Dec 31, 2026');
    expect(formatIsoDate('2026-01-01T00:00:00Z')).toBe('Jan 1, 2026');
    expect(formatIsoDate('garbage')).toBe('garbage');
    expect(formatPeriod('2026-01-04', '2026-08-20')).toBe('Jan 4, 2026 – Aug 20, 2026');
    expect(formatPeriod(undefined, '2026-08-20')).toBe('');
  });
  it('words comparisons neutrally', () => {
    const base = { value: 1, unit: 'USD' };
    expect(formatComparison({ ...base, change: 12.3, changeUnit: '%' }, 'Jul 2026')).toBe('▲ 12.3% vs Jul 2026');
    expect(formatComparison({ ...base, change: -4.1, changeUnit: '%' }, 'Jul 2026')).toBe('▼ 4.1% vs Jul 2026');
    expect(formatComparison({ ...base, change: 0, changeUnit: '%' }, 'Jul 2026')).toBe('No change vs Jul 2026');
    expect(formatComparison({ ...base, change: 1.2, changeUnit: 'pts' }, 'Jul 2026')).toBe('▲ 1.2 pts vs Jul 2026');
    expect(formatComparison({ ...base, change: null, previousValue: 1500 }, 'Jul 2026')).toBe('Previous: $1,500');
    expect(formatComparison({ ...base, change: null, previousValue: null }, 'Jul 2026')).toBe('');
  });
});

describe('ReportPreviewComponent', () => {
  it('shows the period line under the title', () => {
    const { el } = render();
    expect(text(el.querySelector('.period')!)).toBe('Jan 4, 2026 – Aug 20, 2026');
    const { el: el2 } = render({ ...spec, periodStart: undefined, periodEnd: undefined, sections: [] });
    expect(el2.querySelector('.period')).toBeNull();
  });

  it('shows KPI comparison lines and the compared-with label', () => {
    const { el } = render();
    const kpi = section(el, 'Month over month');
    expect(text(kpi.querySelector('.compared')!)).toBe('Aug 2026 compared with Jul 2026');
    const deltas = [...kpi.querySelectorAll('.delta')].map(text);
    expect(deltas).toEqual(['▲ 12.3% vs Jul 2026', '▼ 4.1% vs Jul 2026', 'No change vs Jul 2026', '▲ 1.2 pts vs Jul 2026', 'Previous: 0']);
  });

  it('renders a table with formatted numbers and a bold totals row', () => {
    const { el } = render();
    const t = section(el, 'Totals table');
    expect([...t.querySelectorAll('thead th')].map(text)).toEqual(['Region', 'Amount']);
    expect([...t.querySelectorAll('tbody tr')].map(r => [...r.children].map(text).join(' '))).toEqual(['East $1,200,000', 'West $345.50']);
    expect([...t.querySelector('tfoot tr.totals')!.children].map(text).join(' ')).toBe('Total $1,200,345.50');
    expect(t.querySelector('.table-scroll')).not.toBeNull();
  });

  it('keeps the table disclosure under charts', () => {
    const { el } = render();
    expect(section(el, 'By customer').querySelector('details.table-view table')).not.toBeNull();
  });

  it('shows notes as text with line breaks, never as markup', () => {
    const { el } = render();
    const notes = section(el, 'Notes').querySelector('.notes') as HTMLElement;
    expect(notes.textContent).toBe('Line one <b>x</b>\nLine two');
    expect(notes.querySelector('b')).toBeNull();
    expect(getComputedStyle(notes).whiteSpace).toBe('pre-wrap');
  });

  it('splits the summary into paragraphs', () => {
    const { el } = render();
    expect([...section(el, 'Summary').querySelectorAll('.summary p')].map(text)).toEqual(['First paragraph.', 'Second paragraph.']);
  });

  it('notes when more than three series are not charted', () => {
    const { el, cmp } = render();
    const s = section(el, 'Many series');
    expect(text(s)).toContain('Showing the first 3 of 4 series');
    expect(s.querySelectorAll('thead th').length).toBe(5); // Customer + all 4 series
    const opt = cmp.chartOption(sections[3]) as { series: unknown[] };
    expect(opt.series.length).toBe(3);
  });

  it('draws category groups as horizontal bars with a category y-axis', () => {
    const { cmp } = render();
    const opt = cmp.chartOption(sections[1]) as any;
    expect(opt.yAxis.type).toBe('category');
    expect(opt.yAxis.inverse).toBe(true);
    expect(opt.yAxis.axisLabel.overflow).toBe('truncate');
    expect(opt.xAxis.type).toBe('value');
    expect(opt.series[0].type).toBe('bar');
    expect(opt.series[0].label.show).toBe(true);
    expect(opt.series[0].label.formatter({ value: 1234.5 })).toBe('$1,234.50'); // money series, cents shown with two decimals
    expect(opt.yAxis.data[0]).toBe(longLabel);
  });

  it('draws period groups as a line chart that breaks at nulls', () => {
    const { cmp } = render();
    const opt = cmp.chartOption(sections[2]) as any;
    expect(opt.xAxis.type).toBe('category');
    expect(opt.series.map((x: any) => x.type)).toEqual(['line', 'line']);
    expect(opt.series[0].connectNulls).toBe(false);
    expect(opt.series[0].symbol).toBe('circle');
    expect(opt.series[0].data).toEqual([100, null, 300]);
    // Amount and Cost are both money, so the axis carries the currency
    expect(opt.yAxis.axisLabel.formatter(1500)).toBe('$1,500');
    expect(opt.color).toEqual(['#257de0', '#f47230', '#00b894']);
  });

  it('still builds an option for a legacy chart without groupBy', () => {
    const { cmp } = render();
    const opt = cmp.chartOption(sections[4]) as any;
    expect(opt.xAxis.type).toBe('category');
    expect(opt.xAxis.data).toEqual(['Jan', 'Feb']);
    expect(opt.series[0].type).toBe('bar');
  });

  it('shows currency only on money columns: Hours has none, Revenue and Cost do', () => {
    const mixed: ReportSpecification = {
      ...spec, sections: [
        { type: 'kpi', title: 'K', dataPoints: [], revenueColumn: 'Revenue', costColumn: 'Cost' },
        { type: 'chart', title: 'Hours by month', dataPoints: [], groupBy: 'Date', labels: ['Jan', 'Feb'], series: [{ name: 'Hours', values: [500, 1500] }] },
        { type: 'chart', title: 'Mixed', dataPoints: [], groupBy: 'Customer', labels: ['A'], series: [{ name: 'Revenue', values: [1500] }, { name: 'Hours', values: [8] }] },
        { type: 'table', title: 'By branch', dataPoints: [], groupBy: 'Branch', labels: ['N'], series: [{ name: 'Revenue', values: [84882.5] }, { name: 'Cost', values: [81348] }, { name: 'Hours', values: [1200] }], totals: [84882.5, 81348, 1200] }
      ]
    };
    const { cmp, el } = render(mixed);
    const hours = cmp.chartOption(mixed.sections[1]) as any;
    expect(hours.yAxis.axisLabel.formatter(1500)).toBe('1,500');
    expect(hours.series[0].tooltip.valueFormatter(1500)).toBe('1,500');
    const both = cmp.chartOption(mixed.sections[2]) as any;
    expect(both.xAxis.axisLabel.formatter(1500)).toBe('1,500'); // mixed series: plain axis
    expect(both.series[0].label.formatter({ value: 1500 })).toBe('$1,500');
    expect(both.series[1].label.formatter({ value: 8 })).toBe('8');
    const row = [...section(el, 'By branch').querySelectorAll('tbody tr')[0].children].map(text);
    expect(row).toEqual(['N', '$84,882.50', '$81,348', '1,200']);
  });

  it('uses the rupee symbol for INR', () => {
    const inr: ReportSpecification = { ...spec, currency: 'INR', sections: [
      { type: 'table', title: 'T', dataPoints: [], groupBy: 'Branch', labels: ['N'], series: [{ name: 'Revenue', values: [2865278] }] }
    ] };
    const { el } = render(inr);
    expect(text(section(el, 'T').querySelector('tbody td:last-child')!)).toBe('\u20b92,865,278');
  });
});
