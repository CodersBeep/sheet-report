import { Injectable, computed, signal } from '@angular/core';
import { ColumnMapping } from '../../shared/models/mapping.models';
import { MappingDataset } from '../../shared/models/dataset.models';
import { ReportSection, ReportSpecification } from '../../shared/models/report.models';

/** Holds the in-progress dataset, mappings and chosen template, surviving page refreshes (per browser tab). */
@Injectable({ providedIn: 'root' })
export class WorkflowStore {
  private read<T>(key: string): T | null {
    try { return JSON.parse(sessionStorage.getItem(key) ?? 'null') as T | null; } catch { return null; }
  }
  private write(key: string, value: unknown): void {
    try {
      if (value == null) sessionStorage.removeItem(key); else sessionStorage.setItem(key, JSON.stringify(value));
    } catch { /* storage full: keep working in memory only */ }
  }

  private readonly _dataset = signal(this.read<MappingDataset>('sr.dataset'));
  private readonly _mappings = signal(this.read<ColumnMapping[]>('sr.mappings'));
  private readonly _reportId = signal(this.read<string>('sr.report'));
  private _template = this.read<ReportSection[]>('sr.template');
  private _draft = this.read<ReportSpecification>('sr.draft');

  /** What the step bar needs to know about progress. */
  readonly hasDataset = computed(() => this._dataset() !== null);
  readonly hasMappings = computed(() => (this._mappings()?.length ?? 0) > 0);
  readonly lastReportId = this._reportId.asReadonly();

  /** Forget everything held for this tab (called on sign-out so one user's data isn't left for the next). */
  clear(): void {
    this._dataset.set(null); this._mappings.set(null); this._reportId.set(null); this._template = null; this._draft = null;
    ['sr.dataset', 'sr.mappings', 'sr.template', 'sr.report', 'sr.draft'].forEach(k => this.write(k, null));
  }

  get dataset(): MappingDataset | null { return this._dataset(); }
  set dataset(v: MappingDataset | null) {
    this._dataset.set(v); this._mappings.set(null); this._reportId.set(null); this._draft = null;
    this.write('sr.dataset', v); this.write('sr.mappings', null); this.write('sr.report', null); this.write('sr.draft', null);
  }

  get mappings(): ColumnMapping[] { return this._mappings() ?? []; }
  set mappings(v: ColumnMapping[]) { this._mappings.set(v); this.write('sr.mappings', v); }

  /** The report being built, kept so it survives visiting another page. */
  get draft(): ReportSpecification | null { return this._draft; }
  set draft(v: ReportSpecification | null) { this._draft = v; this.write('sr.draft', v); }

  set lastReport(id: string | null) { this._reportId.set(id); this.write('sr.report', id); }

  /** Sections from a saved template, applied once by the builder. */
  takeTemplate(): ReportSection[] | null { const t = this._template; this._template = null; this.write('sr.template', null); return t; }
  set template(v: ReportSection[] | null) { this._template = v; this.write('sr.template', v); }
}
