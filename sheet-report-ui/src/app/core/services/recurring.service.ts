import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, tap } from 'rxjs';
import { API_URL } from '../api';
import { BillingService } from '../billing/billing.service';
import { ReportSpecification } from '../../shared/models/report.models';

export interface Delivery {
  id: string;
  status: 'PENDING' | 'SENT' | 'FAILED';
  recipients: string[];
  createdAt: string;
  sentAt?: string;
  errorMessage?: string;
}

export interface RecurringSummary {
  id: string;
  name: string;
  recipients: string[];
  reminderDay?: number | null;
  lastRunAt?: string;
  runs: number;
}

export interface RecurringHistoryItem {
  id: string;
  title: string;
  createdAt: string;
  periodStart?: string;
  periodEnd?: string;
  lastDelivery?: Delivery;
}

export interface RecurringDetail {
  id: string;
  name: string;
  recipients: string[];
  reminderDay?: number | null;
  requiredColumns: string[];
  layout: ReportSpecification;
  history: RecurringHistoryItem[];
}

export interface RecurringSettings { name: string; recipients: string[]; reminderDay: number | null; }

/** Recurring ("monthly") reports: a saved setup rebuilt from each new file and sent to the same people. */
@Injectable({ providedIn: 'root' })
export class RecurringService {
  private readonly http = inject(HttpClient);
  private readonly billing = inject(BillingService);
  private readonly url = `${API_URL}/recurring-reports`;

  list(): Observable<RecurringSummary[]> { return this.http.get<RecurringSummary[]>(this.url); }
  get(id: string): Observable<RecurringDetail> { return this.http.get<RecurringDetail>(`${this.url}/${encodeURIComponent(id)}`); }
  create(sourceReportId: string, s: RecurringSettings): Observable<RecurringDetail> {
    return this.http.post<RecurringDetail>(this.url, { sourceReportId, ...s });
  }
  update(id: string, s: RecurringSettings): Observable<RecurringDetail> {
    return this.http.put<RecurringDetail>(`${this.url}/${encodeURIComponent(id)}`, s);
  }
  remove(id: string): Observable<void> { return this.http.delete<void>(`${this.url}/${encodeURIComponent(id)}`); }
  run(id: string, rows: Record<string, unknown>[]): Observable<{ reportId: string }> {
    return this.http.post<{ reportId: string }>(`${this.url}/${encodeURIComponent(id)}/run`, { rows })
      .pipe(tap(() => this.billing.refreshUsage()));
  }

  /** The recurring report a saved report belongs to, or null. */
  forReport(reportId: string): Observable<RecurringSummary | null> {
    return this.http.get<RecurringSummary | null>(`${API_URL}/reports/${encodeURIComponent(reportId)}/recurring`);
  }
  send(reportId: string, recipients: string[] | null, message: string): Observable<Delivery> {
    return this.http.post<Delivery>(`${API_URL}/reports/${encodeURIComponent(reportId)}/send`, { recipients, message });
  }
  deliveries(reportId: string): Observable<Delivery[]> {
    return this.http.get<Delivery[]>(`${API_URL}/reports/${encodeURIComponent(reportId)}/deliveries`);
  }
}

/** "a@x.com, b@y.com" or one per line → a clean list. */
export function parseEmails(text: string): string[] {
  return [...new Set(text.split(/[\s,;]+/).map(e => e.trim()).filter(Boolean))];
}
