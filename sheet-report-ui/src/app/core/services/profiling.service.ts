import { API_URL } from '../api';
import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { map, Observable } from 'rxjs';
import { DataTable, ColumnProfile } from '../../shared/models/dataset.models';

interface ColumnProfileResponse extends Omit<ColumnProfile, 'isDimension' | 'isMeasure'> {
  dimension: boolean;
  measure: boolean;
}

@Injectable({
  providedIn: 'root'
})
export class ProfilingService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = `${API_URL}/profiling`;

  analyzeDataTable(dataTable: DataTable): Observable<ColumnProfile[]> {
    return this.http.post<ColumnProfileResponse[]>(`${this.baseUrl}/analyze`, dataTable).pipe(
      map(profiles => profiles.map(({ dimension, measure, ...profile }) => ({
        ...profile,
        isDimension: dimension,
        isMeasure: measure
      })))
    );
  }
}
