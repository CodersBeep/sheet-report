import { Component, Input, OnInit, computed, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { ReportService } from '../../core/services/report.service';
import type { EChartsOption } from 'echarts';
import { apiError } from '../../core/api-error';
import { formatComparison, formatMetric, formatPeriod } from '../../shared/format';
import { isMoneyName } from '../../shared/units';
import { EchartDirective } from '../../shared/echart.directive';
import { ReportSection, ReportSpecification } from '../../shared/models/report.models';

const MAX_SERIES = 3;
const PAPER = { series: ['#257de0', '#f47230', '#00b894'], text: '#55657e', grid: '#e2e8f1' };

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

  /** The preview is drawn on a white page like the PDF, so charts use the light palette whatever the app theme is. */
  chartOption(s: ReportSection): EChartsOption {
    if (!s.groupBy) return this.legacyChartOption(s);
    const spec = this._spec();
    const isPeriod = !!spec?.periodColumn && s.groupBy === spec.periodColumn;
    const series = this.visibleSeries(s);
    const labels = s.labels ?? [];
    const fmt = this.valueFormatter(s);
    const base = {
      color: PAPER.series,
      textStyle: { color: PAPER.text, fontFamily: 'Manrope Variable, system-ui, sans-serif' },
      tooltip: { trigger: 'axis' as const },
      legend: { top: 0, textStyle: { color: PAPER.text } }
    };
    if (isPeriod) {
      return {
        ...base,
        grid: { left: 16, right: 24, top: 40, bottom: 8, containLabel: true },
        xAxis: { type: 'category' as const, data: labels, axisLine: { lineStyle: { color: PAPER.grid } } },
        yAxis: { type: 'value' as const, axisLabel: { formatter: (v: number) => fmt(v) }, splitLine: { lineStyle: { color: PAPER.grid } } },
        series: series.map(x => ({
          tooltip: { valueFormatter: (v: unknown) => typeof v === 'number' ? this.seriesFormatter(x.name)(v) : 'n/a' },
          name: x.name, type: 'line' as const, data: x.values, connectNulls: false,
          symbol: 'circle', symbolSize: 8, lineStyle: { width: 3 }
        }))
      };
    }
    // Category groups: horizontal bars. The server sorts largest first; an inverse axis puts the first label at the top.
    return {
      ...base,
      grid: { left: 16, right: 56, top: 40, bottom: 8, containLabel: true },
      xAxis: { type: 'value' as const, axisLabel: { formatter: (v: number) => fmt(v) }, splitLine: { lineStyle: { color: PAPER.grid } } },
      yAxis: {
        type: 'category' as const, data: labels, inverse: true,
        axisLine: { lineStyle: { color: PAPER.grid } },
        axisLabel: { width: 130, overflow: 'truncate' as const, ellipsis: '…' }
      },
      series: series.map(x => ({
        tooltip: { valueFormatter: (v: unknown) => typeof v === 'number' ? this.seriesFormatter(x.name)(v) : 'n/a' },
        name: x.name, type: 'bar' as const, data: x.values,
        itemStyle: { borderRadius: [0, 4, 4, 0] }, barMaxWidth: 28,
        label: { show: true, position: 'right' as const, color: PAPER.text, formatter: (p: { value?: unknown }) => typeof p.value === 'number' ? this.seriesFormatter(x.name)(p.value) : '' }
      }))
    };
  }

  /** Grouped charts show at most three series (the paper palette has three colors). */
  visibleSeries(s: ReportSection): NonNullable<ReportSection['series']> {
    const all = s.series ?? [];
    return s.groupBy ? all.slice(0, MAX_SERIES) : all;
  }
  hiddenSeriesCount(s: ReportSection): number {
    return s.groupBy ? Math.max(0, (s.series?.length ?? 0) - MAX_SERIES) : 0;
  }

  /** Columns the report's KPIs treat as revenue or cost: always money. */
  private kpiColumns(): (string | undefined)[] {
    return (this._spec()?.sections ?? []).flatMap(x => [x.revenueColumn, x.costColumn]);
  }
  private seriesUnit(name: string | undefined): string | undefined {
    const currency = this._spec()?.currency;
    return currency && isMoneyName(name, this.kpiColumns()) ? currency : undefined;
  }
  /** The value axis shows currency only when every charted series is money. */
  private valueFormatter(s: ReportSection): (v: number) => string {
    const shown = this.visibleSeries(s);
    const unit = shown.length > 0 && shown.every(x => this.seriesUnit(x.name)) ? this._spec()?.currency : undefined;
    return v => formatMetric(v, unit);
  }
  /** Per-series formatter for tooltips and bar labels. */
  private seriesFormatter(name: string | undefined): (v: number) => string {
    const unit = this.seriesUnit(name);
    return v => formatMetric(v, unit);
  }
  /** A table cell (or total) of series number `index`. */
  cell(s: ReportSection, v: number | null | undefined, index: number): string {
    return formatMetric(v, this.seriesUnit(s.series?.[index]?.name));
  }

  period(): string { const sp = this._spec(); return formatPeriod(sp?.periodStart, sp?.periodEnd); }
  comparison(m: Parameters<typeof formatComparison>[0], s: ReportSection): string { return formatComparison(m, s.previousPeriodLabel); }
  paragraphs(text: string | undefined): string[] { return (text ?? '').split(/\n\s*\n/).map(p => p.trim()).filter(Boolean); }

  private legacyChartOption(s: ReportSection): EChartsOption {
    const type = s.chartType?.toLowerCase() === 'line' ? 'line' : 'bar';
    return {
      color: PAPER.series,
      textStyle: { color: PAPER.text, fontFamily: 'Manrope Variable, system-ui, sans-serif' },
      grid: { left: 56, right: 16, top: 40, bottom: 28 },
      tooltip: { trigger: 'axis' },
      legend: { top: 0, textStyle: { color: PAPER.text } },
      xAxis: { type: 'category' as const, data: s.labels ?? [], axisLine: { lineStyle: { color: PAPER.grid } } },
      yAxis: { type: 'value' as const, splitLine: { lineStyle: { color: PAPER.grid } } },
      series: (s.series ?? []).map(x => ({
        name: x.name, type: type as 'line' | 'bar', data: x.values,
        ...(type === 'bar' ? { itemStyle: { borderRadius: [4, 4, 0, 0] }, barMaxWidth: 36 } : { symbolSize: 8, lineStyle: { width: 3 } })
      }))
    };
  }

  money(m: { value: number | null; unit: string }): string { return formatMetric(m.value, m.unit); }

  /** Branding values were validated by the server; check again before putting them in styles. */
  readonly accent = computed(() => { const c = this._spec()?.branding?.primaryColor; return c && /^#[0-9a-fA-F]{6}$/.test(c) ? c : '#2a56e8'; });
  readonly logo = computed(() => { const l = this._spec()?.branding?.logoUrl; return l && /^data:image\/(png|jpeg);base64,/.test(l) ? l : ''; });

  readonly progress = signal('');

  downloadPdf(): void {
    const id = this.route.snapshot.queryParamMap.get('id');
    if (!id || this.downloading()) return;
    this.downloading.set(true);
    this.errorMessage.set('');
    this.progress.set('Queued…');
    this.reportService.startExport(id).subscribe({
      next: e => this.pollExport(e.id, 0),
      error: e => this.failExport(apiError(e, 'Could not start the PDF export. Is the server running?'))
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
