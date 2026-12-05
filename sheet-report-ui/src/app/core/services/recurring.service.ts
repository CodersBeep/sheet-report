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
  /** Set when the report asked about is one client's report of a split run. */
  clientName?: string;
}

/** One client's report in a split run. */
export interface ClientRun {
  reportId: string;
  name: string;
  recipients: string[];
  lastDelivery?: Delivery;
}

export interface Client { name: string; recipients: string[]; }

export interface RecurringHistoryItem {
  id: string;
  title: string;
  createdAt: string;
  periodStart?: string;
  periodEnd?: string;
  lastDelivery?: Delivery;
  clients: ClientRun[];
}

export interface RecurringDetail {
  id: string;
  name: string;
  recipients: string[];
  reminderDay?: number | null;
  requiredColumns: string[];
  layout: ReportSpecification;
  history: RecurringHistoryItem[];
  splitColumn?: string | null;
  clients: Client[];
}

export interface RecurringSettings {
  name: string;
  recipients: string[];
  reminderDay: number | null;
  /** '' stops splitting; leave out to keep the current setting. */
  splitColumn?: string;
  /** Client name → emails; leave out to keep the current recipients. */
  clientRecipients?: Record<string, string[]>;
}

export interface RunResult { reportId: string; clients: number; clientsWithoutRecipients: string[]; notes: string[]; }

export interface ClientSendResult { sent: { clientName: string; reportId: string; delivery: Delivery }[]; skipped: string[]; }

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
  run(id: string, rows: Record<string, unknown>[]): Observable<RunResult> {
    return this.http.post<RunResult>(`${this.url}/${encodeURIComponent(id)}/run`, { rows })
      .pipe(tap(() => this.billing.refreshUsage()));
  }

  /** The recurring report a saved report belongs to, or null. */
  forReport(reportId: string): Observable<RecurringSummary | null> {
    return this.http.get<RecurringSummary | null>(`${API_URL}/reports/${encodeURIComponent(reportId)}/recurring`);
  }
  send(reportId: string, recipients: string[] | null, message: string): Observable<Delivery> {
    return this.http.post<Delivery>(`${API_URL}/reports/${encodeURIComponent(reportId)}/send`, { recipients, message });
  }
  /** Sends each client report of a split run to its client's recipients. */
  sendToClients(reportId: string, message: string): Observable<ClientSendResult> {
    return this.http.post<ClientSendResult>(`${API_URL}/reports/${encodeURIComponent(reportId)}/send-clients`, { message });
  }
  deliveries(reportId: string): Observable<Delivery[]> {
    return this.http.get<Delivery[]>(`${API_URL}/reports/${encodeURIComponent(reportId)}/deliveries`);
  }
}

/** "a@x.com, b@y.com" or one per line → a clean list. */
export function parseEmails(text: string): string[] {
  return [...new Set(text.split(/[\s,;]+/).map(e => e.trim()).filter(Boolean))];
}
