import { Component, Input, Output, EventEmitter, OnInit, signal, computed, inject } from '@angular/core';
import { CommonModule, TitleCasePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { WorkflowStore } from '../../core/services/workflow.store';
import { ColumnProfile, MappingDataset } from '../../shared/models/dataset.models';
import { ColumnMapping, BUSINESS_MEANINGS, meaningLabel } from '../../shared/models/mapping.models';

@Component({
  selector: 'app-data-mapping',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink, TitleCasePipe],
  templateUrl: './data-mapping.component.html',
  styleUrl: './data-mapping.component.scss'
})
export class DataMappingComponent implements OnInit {
  private readonly store = inject(WorkflowStore);
  private readonly dataset = this.store.dataset ?? undefined;
  private readonly router = inject(Router);

  @Input() profiles: ColumnProfile[] = this.dataset?.profiles ?? [];
  @Input() fileName: string = this.dataset?.fileName ?? 'Dataset';
  @Input() totalRows: number = this.dataset?.totalRows ?? 0;
  @Input() totalColumns: number = this.dataset?.totalColumns ?? 0;
  readonly warnings = this.dataset?.warnings ?? [];
  readonly previewHeaders = this.dataset?.headers ?? [];
  readonly previewRows = this.dataset?.rows?.slice(0, 10) ?? [];

  @Output() mappingConfirmed = new EventEmitter<ColumnMapping[]>();

  readonly mappings = signal<ColumnMapping[]>([]);
  readonly businessMeanings = BUSINESS_MEANINGS;
  readonly filterRole = signal<'ALL' | 'DIMENSION' | 'MEASURE' | 'MODIFIED'>('ALL');
  readonly searchQuery = signal<string>('');

  readonly filteredMappings = computed(() => {
    const query = this.searchQuery().toLowerCase().trim();
    const role = this.filterRole();

    return this.mappings().filter(m => {
      const matchesQuery = !query || m.columnName.toLowerCase().includes(query) || m.businessMeaning.toLowerCase().includes(query);
      if (!matchesQuery) return false;

      if (role === 'DIMENSION') return m.isDimension;
      if (role === 'MEASURE') return m.isMeasure;
      if (role === 'MODIFIED') return m.userModified;
      return true;
    });
  });

  readonly modifiedCount = computed(() => this.mappings().filter(m => m.userModified).length);

  ngOnInit(): void {
    const initialMappings: ColumnMapping[] = this.profiles.map(p => ({
      columnName: p.columnName,
      dataType: p.dataType,
      missingCount: p.missingCount,
      duplicateCount: p.duplicateCount,
      isDimension: p.isDimension,
      isMeasure: p.isMeasure,
      businessMeaning: meaningLabel(p.suggestedBusinessMeaning),
      userModified: false
    }));
    this.mappings.set(initialMappings);
  }

  updateBusinessMeaning(columnName: string, newMeaning: string): void {
    this.mappings.update(list =>
      list.map(m => {
        if (m.columnName === columnName) {
          return {
            ...m,
            businessMeaning: newMeaning,
            userModified: newMeaning !== meaningLabel(this.profiles.find(p => p.columnName === columnName)?.suggestedBusinessMeaning)
          };
        }
        return m;
      })
    );
  }

  toggleDimension(columnName: string): void {
    this.mappings.update(list =>
      list.map(m => {
        if (m.columnName === columnName) {
          const updatedDim = !m.isDimension;
          return {
            ...m,
            isDimension: updatedDim,
            isMeasure: !updatedDim,
            userModified: true
          };
        }
        return m;
      })
    );
  }

  toggleMeasure(columnName: string): void {
    this.mappings.update(list =>
      list.map(m => {
        if (m.columnName === columnName) {
          const updatedMeas = !m.isMeasure;
          return {
            ...m,
            isMeasure: updatedMeas,
            isDimension: !updatedMeas,
            userModified: true
          };
        }
        return m;
      })
    );
  }

  autoFixDefaults(): void {
    this.mappings.update(list =>
      list.map(m => {
        // Intelligent auto-fix rules based on name & type
        let meaning = m.businessMeaning;
        const nameLower = m.columnName.toLowerCase();

        if (nameLower.includes('revenue') || nameLower.includes('sales') || nameLower.includes('amount') || nameLower.includes('price')) {
          meaning = 'Revenue / Sales';
        } else if (nameLower.includes('cost') || nameLower.includes('expense') || nameLower.includes('fee')) {
          meaning = 'Cost / Expense';
        } else if (nameLower.includes('date') || nameLower.includes('time') || nameLower.includes('day')) {
          meaning = 'Transaction Date';
        } else if (nameLower.includes('customer') || nameLower.includes('client')) {
          meaning = 'Customer ID / Name';
        } else if (nameLower.includes('product') || nameLower.includes('item')) {
          meaning = 'Product ID / Name';
        } else if (nameLower.includes('region') || nameLower.includes('country') || nameLower.includes('city') || nameLower.includes('location')) {
          meaning = 'Region / Country / Location';
        } else if (nameLower.includes('qty') || nameLower.includes('quantity') || nameLower.includes('count') || nameLower.includes('volume')) {
          meaning = 'Quantity / Volume';
        }

        return {
          ...m,
          businessMeaning: meaning,
          userModified: meaning !== m.businessMeaning
        };
      })
    );
  }

  confirmMappings(): void {
    this.mappingConfirmed.emit(this.mappings());
    this.store.mappings = this.mappings();
    void this.router.navigate(['/builder']);
  }

  setFilter(role: 'ALL' | 'DIMENSION' | 'MEASURE' | 'MODIFIED'): void {
    this.filterRole.set(role);
  }

  displayCell(value: unknown): string {
    if (value === null || value === undefined || value === '') return '—';
    return typeof value === 'object' ? JSON.stringify(value) : String(value);
  }
}
