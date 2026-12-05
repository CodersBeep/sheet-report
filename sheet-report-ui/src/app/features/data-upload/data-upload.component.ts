import { Component, signal, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { Router } from '@angular/router';
import { catchError, of } from 'rxjs';
import { IngestionService } from '../../core/services/ingestion.service';
import { ProfilingService } from '../../core/services/profiling.service';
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

  readonly isDragging = signal<boolean>(false);
  readonly isLoading = signal<boolean>(false);
  readonly statusMessage = signal<string>('');
  readonly errorMessage = signal<string | null>(null);
  readonly selectedFile = signal<File | null>(null);

  readonly acceptedExtensions = ['.csv', '.xlsx', '.xls'];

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

    this.errorMessage.set(null);
    this.selectedFile.set(file);
  }

  uploadAndAnalyze(): void {
    const file = this.selectedFile();
    if (!file) return;

    // Generate or use default workspaceId
    const workspaceId = '00000000-0000-0000-0000-000000000000';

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

        this.profilingService.analyzeDataTable(dataTable).pipe(
          catchError(() => of(uploadRes.headers.map(columnName => ({
            columnName,
            dataType: DataType.TEXT,
            missingCount: 0,
            duplicateCount: 0,
            isDimension: true,
            isMeasure: false,
            suggestedBusinessMeaning: 'Unmapped / Generic'
          }))))
        ).subscribe(profiles => {
          const { fileName, totalRows, totalColumns, headers, rows } = uploadRes;
          const dataset: MappingDataset = { fileName, totalRows, totalColumns, headers, rows, profiles };
          this.isLoading.set(false);
          this.statusMessage.set('');
          void this.router.navigate(['/mapping'], { state: { dataset } });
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
