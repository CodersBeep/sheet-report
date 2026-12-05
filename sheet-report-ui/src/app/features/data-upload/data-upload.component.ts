import { Component, signal, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { Router } from '@angular/router';
import { catchError, of } from 'rxjs';
import { IngestionService } from '../../core/services/ingestion.service';
import { ProfilingService } from '../../core/services/profiling.service';
import { AuthService } from '../../core/auth/auth.service';
import { WorkflowStore } from '../../core/services/workflow.store';
import { DataType, MappingDataset } from '../../shared/models/dataset.models';

@Component({
  selector: 'app-data-upload',
  standalone: true,
  imports: [CommonModule],
  templateUrl: './data-upload.component.html',
  styleUrl: './data-upload.component.scss'
})
export class DataUploadComponent {
  private readonly ingestionService = inject(IngestionService);
  private readonly profilingService = inject(ProfilingService);

  private readonly router = inject(Router);
  private readonly store = inject(WorkflowStore);
  private readonly auth = inject(AuthService);

  readonly isDragging = signal<boolean>(false);
  readonly isLoading = signal<boolean>(false);
  readonly statusMessage = signal<string>('');
  readonly errorMessage = signal<string | null>(null);
  readonly selectedFile = signal<File | null>(null);

  readonly acceptedExtensions = ['.csv', '.xlsx', '.xls'];
  readonly maxBytes = 10 * 1024 * 1024;

  onDragOver(event: DragEvent): void {
    event.preventDefault();
    event.stopPropagation();
    this.isDragging.set(true);
  }

  onDragLeave(event: DragEvent): void {
    event.preventDefault();
    event.stopPropagation();
    this.isDragging.set(false);
  }

  onDrop(event: DragEvent): void {
    event.preventDefault();
    event.stopPropagation();
    this.isDragging.set(false);

    const files = event.dataTransfer?.files;
    if (files && files.length > 0) {
      this.handleSelectedFile(files[0]);
    }
  }

  onFileSelected(event: Event): void {
    const input = event.target as HTMLInputElement;
    if (input.files && input.files.length > 0) {
      this.handleSelectedFile(input.files[0]);
    }
  }

  handleSelectedFile(file: File): void {
    const fileName = file.name.toLowerCase();
    const isValid = this.acceptedExtensions.some(ext => fileName.endsWith(ext));

    if (!isValid) {
      this.errorMessage.set('Invalid file type. Please upload a CSV or Excel (.xlsx, .xls) file.');
      this.selectedFile.set(null);
      return;
    }

    if (file.size > this.maxBytes) {
      this.errorMessage.set(`This file is ${this.formatFileSize(file.size)}. The limit is 10 MB.`);
      this.selectedFile.set(null);
      return;
    }
    if (file.size === 0) {
      this.errorMessage.set('This file is empty.');
      this.selectedFile.set(null);
      return;
    }

    this.errorMessage.set(null);
    this.selectedFile.set(file);
  }

  uploadAndAnalyze(): void {
    const file = this.selectedFile();
    if (!file) return;

    const workspaceId = this.auth.workspaceId;

    this.isLoading.set(true);
    this.statusMessage.set('Uploading file...');
    this.errorMessage.set(null);

    this.ingestionService.uploadDataset(workspaceId, file).subscribe({
      next: (uploadRes) => {
        this.statusMessage.set('Analyzing structure and column types...');
        const dataTable = {
          headers: uploadRes.headers,
          rows: uploadRes.rows
        };

        let profilingFailed = false;
        this.profilingService.analyzeDataTable(dataTable).pipe(
          catchError(() => { profilingFailed = true; return of(uploadRes.headers.map(columnName => ({
            columnName,
            dataType: DataType.TEXT,
            missingCount: 0,
            duplicateCount: 0,
            isDimension: true,
            isMeasure: false,
            suggestedBusinessMeaning: 'Unmapped / Generic'
          })));})
        ).subscribe(profiles => {
          const { fileName, totalRows, totalColumns, headers, rows } = uploadRes;
          const warnings = [...(uploadRes.warnings ?? [])];
          if (profilingFailed) warnings.push('Column types could not be detected automatically. Check each column\'s role and meaning below.');
          const dataset: MappingDataset = { fileName, totalRows, totalColumns, headers, rows, profiles, warnings };
          this.isLoading.set(false);
          this.statusMessage.set('');
          this.store.dataset = dataset;
          void this.router.navigate(['/mapping']);
        });
      },
      error: (err) => {
        this.isLoading.set(false);
        this.statusMessage.set('');
        const msg = err?.error?.error || 'Failed to upload dataset. Please check the backend connection.';
        this.errorMessage.set(msg);
      }
    });
  }

  /** One-click demo so new users reach a finished report without needing a file handy. */
  useSampleData(): void {
    const csv = [
      'Month,Revenue (USD),Expenses (USD)',
      'Jan,80000,50000', 'Feb,95000,55000', 'Mar,120000,65000',
      'Apr,150000,75000', 'May,180000,90000', 'Jun,220000,110000'
    ].join('\n');
    this.handleSelectedFile(new File([csv], 'sample-monthly-sales.csv', { type: 'text/csv' }));
    this.uploadAndAnalyze();
  }

  clearSelection(): void {
    this.selectedFile.set(null);
    this.errorMessage.set(null);
    this.statusMessage.set('');
  }

  formatFileSize(bytes: number): string {
    if (bytes === 0) return '0 Bytes';
    const k = 1024;
    const sizes = ['Bytes', 'KB', 'MB', 'GB'];
    const i = Math.floor(Math.log(bytes) / Math.log(k));
    return parseFloat((bytes / Math.pow(k, i)).toFixed(2)) + ' ' + sizes[i];
  }
}
