import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { DataTable, FileUploadResponse } from '../../shared/models/dataset.models';

@Injectable({
  providedIn: 'root'
})
export class IngestionService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = 'http://localhost:8080/api';

  uploadDataset(workspaceId: string, file: File): Observable<FileUploadResponse> {
    const formData = new FormData();
    formData.append('file', file);
    return this.http.post<FileUploadResponse>(
      `${this.baseUrl}/workspaces/${workspaceId}/datasets/upload`,
      formData
    );
  }
}
