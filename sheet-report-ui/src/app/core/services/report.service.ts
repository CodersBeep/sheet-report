import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { ReportSpecification } from '../../shared/models/report.models';

@Injectable({ providedIn: 'root' })
export class ReportService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = 'http://localhost:8080/api';

  create(spec: ReportSpecification): Observable<string> {
    return this.http.post(`${this.baseUrl}/reports`, spec, { responseType: 'text' });
  }

  get(id: string): Observable<ReportSpecification> {
    return this.http.get<ReportSpecification>(`${this.baseUrl}/reports/${encodeURIComponent(id)}`);
  }

  downloadPdf(id: string): Observable<Blob> {
    return this.http.get(`${this.baseUrl}/reports/${encodeURIComponent(id)}/pdf`, { responseType: 'blob' });
  }
}
