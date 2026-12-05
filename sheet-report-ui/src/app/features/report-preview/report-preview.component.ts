import { Component, Input, OnInit, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { ReportService } from '../../core/services/report.service';
import type { EChartsOption } from 'echarts';
import { EchartDirective } from '../../shared/echart.directive';
import { ReportSection, ReportSpecification } from '../../shared/models/report.models';

@Component({
  selector: 'app-report-preview',
  standalone: true,
  imports: [CommonModule, EchartDirective, RouterLink],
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

  chartOption(s: ReportSection): EChartsOption {
    const type = s.chartType?.toLowerCase() === 'line' ? 'line' : 'bar';
    const colors = ['--series-1', '--series-2', '--series-3'].map(v => getComputedStyle(document.documentElement).getPropertyValue(v).trim());
    const text = getComputedStyle(document.documentElement).getPropertyValue('--text-2').trim();
    return {
      color: colors,
      textStyle: { color: text },
      grid: { left: 56, right: 16, top: 40, bottom: 28 },
      tooltip: { trigger: 'axis' },
      legend: {},
      xAxis: { type: 'category' as const, data: s.labels ?? [] },
      yAxis: { type: 'value' as const, splitLine: { lineStyle: { opacity: .3 } } },
      series: (s.series ?? []).map(x => ({ name: x.name, type: type as 'line' | 'bar', data: x.values, ...(type === 'bar' ? { itemStyle: { borderRadius: [4, 4, 0, 0] }, barMaxWidth: 36 } : { symbolSize: 8, lineStyle: { width: 2 } }) }))
    };
  }

  readonly progress = signal('');

  downloadPdf(): void {
    const id = this.route.snapshot.queryParamMap.get('id');
    if (!id || this.downloading()) return;
    this.downloading.set(true);
    this.errorMessage.set('');
    this.progress.set('Queued…');
    this.reportService.startExport(id).subscribe({
      next: e => this.pollExport(e.id, 0),
      error: () => this.failExport('Could not start the PDF export. Is the server running?')
    });
  }

  private pollExport(exportId: string, attempt: number): void {
    if (attempt > 90) { this.failExport('The PDF is taking too long. Please try again.'); return; }
    this.reportService.exportStatus(exportId).subscribe({
      next: e => {
        if (e.status === 'COMPLETED') { this.saveExport(exportId); return; }
        if (e.status === 'FAILED') { this.failExport(e.errorMessage || 'The PDF could not be generated.'); return; }
        this.progress.set(e.status === 'RUNNING' ? 'Rendering…' : e.errorMessage ?? 'Queued…');
        setTimeout(() => this.pollExport(exportId, attempt + 1), 1000);
      },
      error: () => this.failExport('Lost connection to the server while generating the PDF.')
    });
  }

  private saveExport(exportId: string): void {
    this.reportService.downloadExport(exportId).subscribe({
      next: pdf => {
        const url = URL.createObjectURL(pdf);
        const link = document.createElement('a');
        link.href = url;
        link.download = `${(this.specSignal()?.title ?? 'report').replace(/[^\w\- ]+/g, '').trim() || 'report'}.pdf`;
        link.click();
        setTimeout(() => URL.revokeObjectURL(url), 60_000);
        this.downloading.set(false);
        this.progress.set('');
      },
      error: () => this.failExport('The PDF was created but could not be downloaded.')
    });
  }

  private failExport(message: string): void {
    this.downloading.set(false);
    this.progress.set('');
    this.errorMessage.set(message);
  }
}
