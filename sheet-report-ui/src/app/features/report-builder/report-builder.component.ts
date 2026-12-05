import { Component, effect, signal, inject } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { apiError } from '../../core/api-error';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { WorkflowStore } from '../../core/services/workflow.store';
import { TemplateService } from '../../core/services/template.service';
import { ColumnMapping } from '../../shared/models/mapping.models';
import { ReportService } from '../../core/services/report.service';
import { ReportSpecification, ReportSection } from '../../shared/models/report.models';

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
  readonly spec = signal<ReportSpecification>(this.store.draft ?? {
    title: 'Monthly Business Report',
    theme: 'default',
    sections: []
  });

  readonly notice = signal('');
  readonly templateName = signal('');
  readonly savingTemplate = signal(false);

  constructor() {
    // Keep the draft while someone checks another page, so leaving the builder never loses their work.
    effect(() => { this.store.draft = this.spec(); });
    const sections = this.store.takeTemplate();
    if (!sections) return;
    const known = new Set(this.mappings.map(m => m.columnName));
    const missing = new Set<string>();
    const kept = sections.map(s => {
      s.dataPoints.filter(c => !known.has(c)).forEach(c => missing.add(c));
      return { ...s, dataPoints: s.dataPoints.filter(c => known.has(c)) };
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

  setTitle(title: string): void { this.spec.update(s => ({ ...s, title })); }

  patch(index: number, change: Partial<ReportSection>): void {
    this.spec.update(s => ({ ...s, sections: s.sections.map((x, i) => (i === index ? { ...x, ...change } : x)) }));
  }

  private defaults(type: ReportSection['type']): ReportSection {
    const dim = this.dimensionColumns[0]?.columnName;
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
      case 'chart': return { type, title: 'Trend', chartType: 'line', dataPoints: [dim, ...measures.slice(0, 2)].filter((x): x is string => !!x) };
      default: return { type, title: 'Summary', dataPoints: [] };
    }
  }

  addSection(type: ReportSection['type']): void {
    this.spec.update(s => ({ ...s, sections: [...s.sections, this.defaults(type)] }));
  }

  quickStart(): void {
    this.spec.update(s => ({ ...s, sections: (['kpi', 'chart', 'summary'] as const).map(t => this.defaults(t)) }));
  }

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

  /** Suggests a currency from a header such as "Revenue (INR)"; the user still confirms it. */
  private suggestCurrency(): string {
    const col = this.spec().sections.find(s => s.revenueColumn)?.revenueColumn ?? '';
    const code = /\(([A-Z]{3})\)/.exec(col)?.[1] ?? '';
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
