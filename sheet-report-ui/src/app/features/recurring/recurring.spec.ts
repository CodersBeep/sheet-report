import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { parseEmails } from '../../core/services/recurring.service';
import { TemplateService } from '../../core/services/template.service';
import { installFakeStorage } from '../../testing-storage';
import { ordinal } from './recurring-format';

describe('recurring helpers', () => {
  it('parses a list of emails written any common way, without duplicates', () => {
    expect(parseEmails('a@x.com, b@y.com;c@z.com\nd@w.com  a@x.com')).toEqual(['a@x.com', 'b@y.com', 'c@z.com', 'd@w.com']);
    expect(parseEmails('  ')).toEqual([]);
  });
  it('writes ordinals', () => {
    expect([1, 2, 3, 4, 11, 12, 13, 21, 22, 23, 28].map(ordinal))
      .toEqual(['1st', '2nd', '3rd', '4th', '11th', '12th', '13th', '21st', '22nd', '23rd', '28th']);
  });
});

describe('TemplateService.save', () => {
  it('keeps grouping, comparison and notes settings but drops computed values', () => {
    installFakeStorage();
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const service = TestBed.inject(TemplateService);
    const http = TestBed.inject(HttpTestingController);
    service.save('Monthly', [
      { type: 'kpi', title: 'K', dataPoints: [], revenueColumn: 'Revenue', compare: true, metrics: [{ name: 'Total', value: 1, unit: 'USD' }] },
      { type: 'chart', title: 'C', dataPoints: [], groupBy: 'Region', measures: ['Revenue'], topN: 5, labels: ['East'] },
      { type: 'summary', title: 'S', dataPoints: [], text: 'Computed.' },
      { type: 'notes', title: 'N', dataPoints: [], text: 'My notes' }
    ]).subscribe();
    const body = http.expectOne(() => true).request.body as { layout: { sections: Record<string, unknown>[] } };
    const [kpi, chart, summary, notes] = body.layout.sections;
    expect(kpi['compare']).toBe(true);
    expect(kpi['metrics']).toBeUndefined();
    expect(chart['groupBy']).toBe('Region');
    expect(chart['measures']).toEqual(['Revenue']);
    expect(chart['topN']).toBe(5);
    expect(chart['labels']).toBeUndefined();
    expect(summary['text']).toBeUndefined();
    expect(notes['text']).toBe('My notes');
  });
});
