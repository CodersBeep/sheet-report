import { Component, Input, OnInit, computed, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { ReportService } from '../../core/services/report.service';
import { Delivery, RecurringService, RecurringSummary, parseEmails } from '../../core/services/recurring.service';
import { REMINDER_DAYS, ordinal } from '../recurring/recurring-format';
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
  imports: [CommonModule, FormsModule, EchartDirective, RouterLink],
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

  private readonly recurringService = inject(RecurringService);
  readonly reportId = signal<string | null>(null);
  readonly recurring = signal<RecurringSummary | null>(null);
  readonly lastDelivery = signal<Delivery | null>(null);
  readonly panel = signal<'monthly' | 'send' | null>(null);
  readonly busy = signal(false);
  readonly reminderDays = REMINDER_DAYS;
  readonly ordinal = ordinal;
  monthlyName = '';
  monthlyRecipients = '';
  monthlyReminder: number | null = 1;
  sendTo = '';
  sendMessage = '';

  ngOnInit(): void {
    const id = this.route.snapshot.queryParamMap.get('id');
    if (!id) return;
    this.reportId.set(id);
    this.reportService.get(id).subscribe({
      next: spec => this._spec.set(spec),
      error: () => this.errorMessage.set('Could not load the report.')
    });
    this.recurringService.forReport(id).subscribe({ next: r => this.recurring.set(r), error: () => { /* optional */ } });
    this.recurringService.deliveries(id).subscribe({ next: d => this.lastDelivery.set(d[0] ?? null), error: () => { /* optional */ } });
  }

  openPanel(which: 'monthly' | 'send'): void {
    if (this.panel() === which) { this.panel.set(null); return; }
    this.errorMessage.set('');
    if (which === 'monthly' && !this.monthlyName) this.monthlyName = this._spec()?.title ?? '';
    if (which === 'send' && !this.sendTo) this.sendTo = (this.recurring()?.recipients ?? []).join(', ');
    this.panel.set(which);
  }

  makeMonthly(): void {
    const id = this.reportId();
    if (!id || this.busy()) return;
    this.busy.set(true);
    this.errorMessage.set('');
    this.recurringService.create(id, { name: this.monthlyName, recipients: parseEmails(this.monthlyRecipients), reminderDay: this.monthlyReminder })
      .subscribe({
        next: d => {
          this.busy.set(false);
          this.panel.set(null);
          this.recurring.set({ id: d.id, name: d.name, recipients: d.recipients, reminderDay: d.reminderDay, runs: d.history.length });
        },
        error: e => { this.busy.set(false); this.errorMessage.set(apiError(e, 'Could not save the monthly report.')); }
      });
  }

  send(): void {
    const id = this.reportId();
    const to = parseEmails(this.sendTo);
    if (!id || this.busy()) return;
    if (!to.length) { this.errorMessage.set('Add at least one email address.'); return; }
    this.busy.set(true);
    this.errorMessage.set('');
    this.recurringService.send(id, to, this.sendMessage).subscribe({
      next: d => { this.busy.set(false); this.panel.set(null); this.lastDelivery.set(d); this.pollDelivery(id, d.id, 0); },
      error: e => { this.busy.set(false); this.errorMessage.set(apiError(e, 'Could not send the report.')); }
    });
  }

  /** The PDF is rendered in the background; follow the delivery until it is sent or fails. */
  private pollDelivery(reportId: string, deliveryId: string, attempt: number): void {
    if (attempt > 90) return;
    setTimeout(() => this.recurringService.deliveries(reportId).subscribe({
      next: list => {
        const d = list.find(x => x.id === deliveryId);
        if (!d) return;
        this.lastDelivery.set(d);
        if (d.status === 'PENDING') this.pollDelivery(reportId, deliveryId, attempt + 1);
      }
    }), 1000);
  }

  deliveryText(d: Delivery): string {
    const to = d.recipients.join(', ');
    if (d.status === 'SENT') return `Sent to ${to} on ${new Date(d.sentAt ?? d.createdAt).toLocaleDateString('en-US', { month: 'short', day: 'numeric', year: 'numeric' })}.`;
    if (d.status === 'PENDING') return `Sending to ${to}…`;
    return `Not sent: ${d.errorMessage ?? 'something went wrong.'}`;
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
      textStyle: { color: PAPER.text, fontFamily: 'Public Sans Variable, system-ui, sans-serif' },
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
      textStyle: { color: PAPER.text, fontFamily: 'Public Sans Variable, system-ui, sans-serif' },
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
