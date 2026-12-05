import { Component, effect, signal, inject } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { apiError } from '../../core/api-error';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { WorkflowStore } from '../../core/services/workflow.store';
import { TemplateService } from '../../core/services/template.service';
import { ColumnMapping } from '../../shared/models/mapping.models';
import { ReportService, ReportTemplateInfo, SuggestColumn } from '../../core/services/report.service';
import { Aggregation, Granularity, ReportSpecification, ReportSection } from '../../shared/models/report.models';
import { UNIT_MESSAGE, isDateColumn, isMoney, isMoneyName, unitsCompatible } from '../../shared/units';

export const NOTES_LIMIT = 5000;
const GRANULARITY_WORD: Record<Granularity, string> = { MONTH: 'month', QUARTER: 'quarter', YEAR: 'year' };

@Component({
  selector: 'app-report-builder',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink],
  templateUrl: './report-builder.component.html',
  styleUrl: './report-builder.component.scss'
})
export class ReportBuilderComponent {
  private readonly router = inject(Router);
  private readonly reportService = inject(ReportService);
  private readonly store = inject(WorkflowStore);
  private readonly templates = inject(TemplateService);
  readonly mappings: ColumnMapping[] = this.store.mappings;
  private readonly rows: Record<string, unknown>[] = this.store.dataset?.rows ?? [];
  readonly dimensionColumns = this.mappings.filter(mapping => mapping.isDimension);
  readonly measureColumns = this.mappings.filter(mapping => mapping.isMeasure);
  readonly errorMessage = signal('');
  readonly isSaving = signal(false);
  readonly dateColumns = this.mappings.filter(isDateColumn);
  /** Category columns for grouping; dates are grouped through the reporting period instead. */
  readonly categoryColumns = this.dimensionColumns.filter(d => !isDateColumn(d));
  readonly spec = signal<ReportSpecification>(this.store.draft ?? {
    title: 'Monthly Business Report',
    theme: 'default',
    periodColumn: this.dateColumns[0]?.columnName,
    granularity: 'MONTH',
    sections: []
  });

  readonly templateCards = signal<ReportTemplateInfo[]>([]);
  readonly suggesting = signal(false);
  /** Index of the section whose last value pick was refused by the unit rule. */
  readonly unitErrorAt = signal<number | null>(null);
  readonly unitMessage = UNIT_MESSAGE;
  readonly notesLimit = NOTES_LIMIT;
  readonly granularities: { value: Granularity; label: string }[] = [
    { value: 'MONTH', label: 'Monthly' }, { value: 'QUARTER', label: 'Quarterly' }, { value: 'YEAR', label: 'Yearly' }
  ];
  readonly aggregations: { value: Aggregation; label: string }[] = [
    { value: 'SUM', label: 'Total' }, { value: 'AVG', label: 'Average' }, { value: 'COUNT', label: 'Count' },
    { value: 'MIN', label: 'Minimum' }, { value: 'MAX', label: 'Maximum' }
  ];
  readonly topChoices = [5, 8, 10];

  readonly notice = signal('');
  readonly templateName = signal('');
  readonly savingTemplate = signal(false);

  constructor() {
    // Keep the draft while someone checks another page, so leaving the builder never loses their work.
    effect(() => { this.store.draft = this.spec(); });
    if (this.mappings.length) {
      this.reportService.templates().subscribe({ next: t => this.templateCards.set(t ?? []), error: () => this.templateCards.set([]) });
    }
    const sections = this.store.takeTemplate();
    if (!sections) return;
    const known = new Set(this.mappings.map(m => m.columnName));
    const missing = new Set<string>();
    const kept = sections.map(s => {
      s.dataPoints.filter(c => !known.has(c)).forEach(c => missing.add(c));
      const next: ReportSection = { ...s, dataPoints: s.dataPoints.filter(c => known.has(c)) };
      if (s.groupBy && !known.has(s.groupBy)) { missing.add(s.groupBy); next.groupBy = undefined; }
      if (s.measures) {
        s.measures.filter(c => !known.has(c)).forEach(c => missing.add(c));
        next.measures = s.measures.filter(c => known.has(c));
      }
      return next;
    });
    this.spec.update(sp => ({ ...sp, sections: kept }));
    if (missing.size) this.notice.set(`This dataset has no column named ${[...missing].join(', ')}. Pick replacements in the affected sections.`);
  }

  saveTemplate(): void {
    const name = this.templateName().trim();
    if (!name || this.savingTemplate()) return;
    this.savingTemplate.set(true);
    this.templates.save(name, this.spec().sections).subscribe({
      next: () => { this.savingTemplate.set(false); this.templateName.set(''); this.notice.set(`Saved template “${name}”.`); },
      error: () => { this.savingTemplate.set(false); this.errorMessage.set('Could not save the template.'); }
    });
  }

  readonly draggedIndex = signal<number | null>(null);

  readonly currencies = ['USD', 'CAD', 'EUR', 'GBP', 'INR', 'AUD', ''];
  readonly overLimit = signal(false);
  readonly measureNames = this.measureColumns.map(m => m.columnName);

  setCurrency(currency: string): void { this.spec.update(s => ({ ...s, currency })); }

  setKpiMode(index: number, mode: 'revenue' | 'aggregate'): void {
    this.patch(index, mode === 'revenue'
      ? { revenueColumn: this.measureNames[0], dataPoints: [], aggregation: undefined }
      : { revenueColumn: undefined, costColumn: undefined, dataPoints: this.measureNames.slice(0, 1), aggregation: 'SUM' });
  }

  suggestedHint(): string { return this.suggestCurrency(); }

  setPeriodColumn(column: string): void {
    this.spec.update(s => ({
      ...s,
      periodColumn: column || undefined,
      granularity: column ? (s.granularity ?? 'MONTH') : s.granularity,
      sections: column ? s.sections : s.sections.map(x => (x.compare ? { ...x, compare: false } : x))
    }));
  }

  setGranularity(granularity: Granularity): void { this.spec.update(s => ({ ...s, granularity })); }

  periodWord(): string { return GRANULARITY_WORD[this.spec().granularity ?? 'MONTH']; }

  /** Group-by choices: the period column first (when set), then category columns. */
  groupOptions(current?: string): { value: string; label: string }[] {
    const period = this.spec().periodColumn;
    const opts: { value: string; label: string }[] = [];
    if (period) opts.push({ value: period, label: `${period} (by ${this.periodWord()})` });
    this.categoryColumns.forEach(d => { if (d.columnName !== period) opts.push({ value: d.columnName, label: d.columnName }); });
    if (current && !opts.some(o => o.value === current)) opts.push({ value: current, label: current });
    return opts;
  }

  isPeriodGroup(s: ReportSection): boolean {
    const period = this.spec().periodColumn;
    return !!period && s.groupBy === period;
  }

  setGroupBy(index: number, column: string): void {
    const s = this.spec().sections[index];
    const byPeriod = column === this.spec().periodColumn;
    this.patch(index, {
      groupBy: column,
      topN: byPeriod ? undefined : (s.topN ?? (s.type === 'table' ? 10 : 8)),
      ...(s.type === 'chart' ? { chartType: byPeriod ? 'line' : 'bar' } : {})
    });
  }

  setTopN(index: number, value: string): void { this.patch(index, { topN: value === 'all' ? undefined : Number(value) }); }

  toggleMeasure(index: number, column: string): void {
    const current = this.spec().sections[index].measures ?? [];
    if (current.includes(column)) {
      if (current.length > 1) this.patch(index, { measures: current.filter(c => c !== column) });
      this.unitErrorAt.set(null);
      return;
    }
    const selected = current.map(n => this.mappings.find(m => m.columnName === n)).filter((m): m is ColumnMapping => !!m);
    const candidate = this.mappings.find(m => m.columnName === column);
    if (candidate && !unitsCompatible(selected, candidate)) { this.unitErrorAt.set(index); return; }
    this.unitErrorAt.set(null);
    this.patch(index, { measures: [...current, column] });
  }

  setNotes(index: number, text: string): void { this.patch(index, { text: text.slice(0, NOTES_LIMIT) }); }

  /** Charts and tables saved before grouping existed keep working; this moves one to the grouped form. */
  isLegacy(s: ReportSection): boolean { return (s.type === 'chart' || s.type === 'table') && !s.groupBy; }

  groupInstead(index: number): void {
    const fresh = this.defaults(this.spec().sections[index].type);
    this.patch(index, { groupBy: fresh.groupBy, measures: fresh.measures, aggregation: fresh.aggregation, topN: fresh.topN, chartType: fresh.chartType });
  }

  /** Columns sent to the server's suggestion endpoint; no row data leaves the browser here. */
  suggestColumns(): SuggestColumn[] {
    return this.mappings.map(m => ({
      columnName: m.columnName, dataType: m.dataType, role: m.isMeasure ? 'VALUE' : 'CATEGORY', businessMeaning: m.businessMeaning
    }));
  }

  suggest(templateId: string): void {
    if (this.suggesting()) return;
    this.suggesting.set(true);
    this.notice.set('');
    this.reportService.suggest(templateId, this.suggestColumns()).subscribe({
      next: result => {
        this.suggesting.set(false);
        this.spec.update(s => ({
          ...s,
          title: result.title || s.title,
          periodColumn: result.periodColumn,
          granularity: result.granularity ?? s.granularity ?? 'MONTH',
          sections: (result.sections ?? []).map(x => ({ ...x, dataPoints: x.dataPoints ?? [] }))
        }));
      },
      error: () => {
        this.suggesting.set(false);
        this.quickStart();
        this.notice.set('Couldn\'t load suggestions, so we used a basic layout.');
      }
    });
  }

  setTitle(title: string): void { this.spec.update(s => ({ ...s, title })); }

  patch(index: number, change: Partial<ReportSection>): void {
    this.spec.update(s => ({ ...s, sections: s.sections.map((x, i) => (i === index ? { ...x, ...change } : x)) }));
  }

  private defaults(type: ReportSection['type']): ReportSection {
    const dim = this.categoryColumns[0]?.columnName;
    const measures = this.measureColumns.map(m => m.columnName);
    switch (type) {
      case 'kpi': {
        // Prefilled only from meanings the user confirmed on the mapping page; always editable below.
        const byMeaning = (m: string) => this.mappings.find(x => x.businessMeaning === m && x.isMeasure)?.columnName;
        const revenueColumn = byMeaning('Revenue / Sales');
        return revenueColumn
          ? { type, title: 'Key metrics', dataPoints: [], revenueColumn, costColumn: byMeaning('Cost / Expense') }
          : { type, title: 'Key metrics', dataPoints: measures.slice(0, 1), aggregation: 'SUM' };
      }
      case 'chart':
      case 'table': {
        const period = this.spec().periodColumn;
        const groupBy = period ?? dim ?? this.mappings[0]?.columnName;
        const byPeriod = !!period && groupBy === period;
        const base: ReportSection = { type, title: type === 'chart' ? (byPeriod ? 'Trend' : 'Breakdown') : 'Details', dataPoints: [], groupBy, measures: measures.slice(0, 1), aggregation: 'SUM' };
        if (!byPeriod) base.topN = type === 'table' ? 10 : 8;
        if (type === 'chart') base.chartType = byPeriod ? 'line' : 'bar';
        return base;
      }
      case 'notes': return { type, title: 'Notes', dataPoints: [], text: '' };
      default: return { type, title: 'Summary', dataPoints: [] };
    }
  }

  addSection(type: ReportSection['type']): void {
    this.spec.update(s => ({ ...s, sections: [...s.sections, this.defaults(type)] }));
  }

  quickStart(): void {
    this.spec.update(s => ({ ...s, sections: (['kpi', 'chart', 'summary'] as const).map(t => this.defaults(t)) }));
  }

  setCompare(index: number, compare: boolean): void { this.patch(index, { compare }); }

  toggleColumn(index: number, column: string): void {
    const current = this.spec().sections[index].dataPoints;
    this.patch(index, { dataPoints: current.includes(column) ? current.filter(c => c !== column) : [...current, column] });
  }

  move(index: number, delta: number): void {
    this.spec.update(s => {
      const arr = [...s.sections];
      const [item] = arr.splice(index, 1);
      arr.splice(index + delta, 0, item);
      return { ...s, sections: arr };
    });
  }

  removeSection(i: number): void {
    this.spec.update(s => ({ ...s, sections: s.sections.filter((_, idx) => idx !== i) }));
  }

  onDragStart(i: number): void { this.draggedIndex.set(i); }
  onDrop(i: number): void {
    const from = this.draggedIndex();
    if (from === null || from === i) return;
    this.spec.update(s => {
      const arr = [...s.sections];
      const [moved] = arr.splice(from, 1);
      arr.splice(i, 0, moved);
      return { ...s, sections: arr };
    });
    this.draggedIndex.set(null);
  }

  /**
   * Suggests a currency from a header such as "Revenue (INR)"; the user still confirms it. A file with no money
   * column (scores, counts, hours) gets no currency, so nothing is shown with a "$".
   */
  private suggestCurrency(): string {
    const revenue = this.spec().sections.find(s => s.revenueColumn)?.revenueColumn;
    const money = this.mappings.find(m => m.isMeasure && (isMoney(m) || isMoneyName(m.columnName)));
    if (!revenue && !money) return '';
    const code = /\(([A-Z]{3})\)/.exec(revenue ?? money?.columnName ?? '')?.[1] ?? '';
    return code && this.currencies.includes(code) ? code : 'USD'; // US default; a currency named in the header wins
  }

  saveAndPreview(): void {
    if (this.isSaving()) return;
    if (this.spec().currency === undefined) this.setCurrency(this.suggestCurrency());
    this.isSaving.set(true);
    this.errorMessage.set('');
    (this.rows.length ? this.reportService.generate(this.spec(), this.rows) : this.reportService.create(this.spec())).subscribe({
      next: id => {
        this.store.lastReport = id;
        this.isSaving.set(false);
        void this.router.navigate(['/preview'], { queryParams: { id } });
      },
      error: (e: unknown) => {
        this.isSaving.set(false);
        if (e instanceof HttpErrorResponse && e.status === 402) {
          this.overLimit.set(true);
          this.errorMessage.set('You have used all of this month\'s reports on your plan.');
          return;
        }
        this.errorMessage.set(apiError(e, 'Could not save the report. Check the backend connection and try again.'));
      }
    });
  }
}
