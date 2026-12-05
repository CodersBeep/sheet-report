import { Component, Input, OnInit, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { ActivatedRoute } from '@angular/router';
import { ReportService } from '../../core/services/report.service';
import { ReportSpecification } from '../../shared/models/report.models';

@Component({
  selector: 'app-report-preview',
  standalone: true,
  imports: [CommonModule],
  templateUrl: './report-preview.component.html',
  styleUrl: './report-preview.component.scss'
})
export class ReportPreviewComponent implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly reportService = inject(ReportService);
  readonly errorMessage = signal('');
  readonly downloading = signal(false);
  @Input() set spec(value: ReportSpecification | null) { this._spec.set(value); }
  private readonly _spec = signal<ReportSpecification | null>(null);
  readonly specSignal = this._spec;

  ngOnInit(): void {
    const id = this.route.snapshot.queryParamMap.get('id');
    if (!id) return;
    this.reportService.get(id).subscribe({
      next: spec => this._spec.set(spec),
      error: () => this.errorMessage.set('Could not load the report.')
    });
  }

  downloadPdf(): void {
    const id = this.route.snapshot.queryParamMap.get('id');
    if (!id || this.downloading()) return;
    this.downloading.set(true);
    this.errorMessage.set('');
    this.reportService.downloadPdf(id).subscribe({
      next: pdf => {
        const url = URL.createObjectURL(pdf);
        const link = document.createElement('a');
        link.href = url;
        link.download = 'report.pdf';
        link.click();
        setTimeout(() => URL.revokeObjectURL(url), 60_000);
        this.downloading.set(false);
      },
      error: () => {
        this.downloading.set(false);
        this.errorMessage.set('Could not generate the PDF. Check that the PDF worker is installed.');
      }
    });
  }
}
