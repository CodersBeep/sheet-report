import { API_URL } from '../api';
import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, tap } from 'rxjs';
import { BillingService } from '../billing/billing.service';
import { ReportSpecification } from '../../shared/models/report.models';

@Injectable({ providedIn: 'root' })
export class ReportService {
  private readonly http = inject(HttpClient);
  private readonly billing = inject(BillingService);
  private readonly baseUrl = API_URL;

  create(spec: ReportSpecification): Observable<string> {
    return this.http.post(`${this.baseUrl}/reports`, spec, { responseType: 'text' });
  }

  generate(spec: ReportSpecification, rows: Record<string, unknown>[]): Observable<string> {
    return this.http.post(`${this.baseUrl}/reports/generate`, { spec, rows }, { responseType: 'text' }).pipe(tap(() => this.billing.refreshUsage()));
  }

  templates(): Observable<ReportTemplateInfo[]> {
    return this.http.get<ReportTemplateInfo[]>(`${this.baseUrl}/reports/templates`);
  }

  suggest(templateId: string, columns: SuggestColumn[]): Observable<ReportSpecification> {
    return this.http.post<ReportSpecification>(`${this.baseUrl}/reports/suggest`, { templateId, columns });
  }

  get(id: string): Observable<ReportSpecification> {
    return this.http.get<ReportSpecification>(`${this.baseUrl}/reports/${encodeURIComponent(id)}`);
  }

  startExport(reportId: string): Observable<ExportStatus> {
    return this.http.post<ExportStatus>(`${this.baseUrl}/exports`, { reportVersionId: reportId });
  }

  exportStatus(exportId: string): Observable<ExportStatus> {
    return this.http.get<ExportStatus>(`${this.baseUrl}/exports/${encodeURIComponent(exportId)}`);
  }

  downloadExport(exportId: string): Observable<Blob> {
    return this.http.get(`${this.baseUrl}/exports/${encodeURIComponent(exportId)}/download`, { responseType: 'blob' });
  }
}

export interface ReportTemplateInfo { id: string; name: string; description: string; }

export interface SuggestColumn {
  columnName: string;
  dataType: string;
  role: 'CATEGORY' | 'VALUE';
  businessMeaning: string;
}

export interface ExportStatus {
  id: string;
  status: 'PENDING' | 'RUNNING' | 'COMPLETED' | 'FAILED';
  errorMessage?: string;
}
