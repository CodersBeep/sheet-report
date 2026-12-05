import { Injectable } from '@angular/core';
import { ColumnMapping } from '../../shared/models/mapping.models';
import { MappingDataset } from '../../shared/models/dataset.models';
import { ReportSection } from '../../shared/models/report.models';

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

  private _dataset = this.read<MappingDataset>('sr.dataset');
  private _mappings = this.read<ColumnMapping[]>('sr.mappings');
  private _template = this.read<ReportSection[]>('sr.template');

  /** Forget everything held for this tab (called on sign-out so one user's data isn't left for the next). */
  clear(): void {
    this._dataset = null; this._mappings = null; this._template = null;
    ['sr.dataset', 'sr.mappings', 'sr.template'].forEach(k => this.write(k, null));
  }

  get dataset(): MappingDataset | null { return this._dataset; }
  set dataset(v: MappingDataset | null) { this._dataset = v; this._mappings = null; this.write('sr.dataset', v); this.write('sr.mappings', null); }

  get mappings(): ColumnMapping[] { return this._mappings ?? []; }
  set mappings(v: ColumnMapping[]) { this._mappings = v; this.write('sr.mappings', v); }

  /** Sections from a saved template, applied once by the builder. */
  takeTemplate(): ReportSection[] | null { const t = this._template; this._template = null; this.write('sr.template', null); return t; }
  set template(v: ReportSection[] | null) { this._template = v; this.write('sr.template', v); }
}
