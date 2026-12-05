import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { API_URL } from '../api';
import { AuthService } from '../auth/auth.service';
import { ReportSection } from '../../shared/models/report.models';

export interface SavedTemplate { id: string; name: string; layout: { sections: ReportSection[] }; }
export interface ReportSummary { id: string; title: string; createdAt: string; }

@Injectable({ providedIn: 'root' })
export class TemplateService {
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthService);
  private get url(): string { return `${API_URL}/workspaces/${this.auth.workspaceId}/templates`; }

  list(): Observable<SavedTemplate[]> { return this.http.get<SavedTemplate[]>(this.url); }
  save(name: string, sections: ReportSection[]): Observable<SavedTemplate> {
    // Computed values are stripped: a template is a layout, not a snapshot of one dataset's numbers.
    const layout = { sections: sections.map(({ type, title, dataPoints, chartType, revenueColumn, costColumn, aggregation }) => ({ type, title, dataPoints, chartType, revenueColumn, costColumn, aggregation })) };
    return this.http.post<SavedTemplate>(this.url, { name, layout });
  }
  remove(id: string): Observable<void> { return this.http.delete<void>(`${this.url}/${id}`); }
  reports(): Observable<ReportSummary[]> { return this.http.get<ReportSummary[]>(`${API_URL}/reports`); }
}
