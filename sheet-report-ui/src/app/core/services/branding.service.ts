import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { BrandingConfig } from '../../shared/models/report.models';

@Injectable({ providedIn: 'root' })
export class BrandingService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = 'http://localhost:8080/api';

  get(workspaceId: string): Observable<BrandingConfig> {
    return this.http.get<BrandingConfig>(`${this.baseUrl}/workspaces/${workspaceId}/branding`);
  }

  save(workspaceId: string, config: BrandingConfig): Observable<BrandingConfig> {
    return this.http.put<BrandingConfig>(`${this.baseUrl}/workspaces/${workspaceId}/branding`, config);
  }
}