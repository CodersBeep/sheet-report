import { Component, signal, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { Location } from '@angular/common';
import { ColumnMapping } from '../../shared/models/mapping.models';
import { ReportService } from '../../core/services/report.service';
import { ReportSpecification, ReportSection } from '../../shared/models/report.models';

@Component({
  selector: 'app-report-builder',
  standalone: true,
  imports: [CommonModule, FormsModule],
  templateUrl: './report-builder.component.html',
  styleUrl: './report-builder.component.scss'
})
export class ReportBuilderComponent {
  private readonly router = inject(Router);
  private readonly reportService = inject(ReportService);
  readonly mappings = (inject(Location).getState() as { mappings?: ColumnMapping[] } | null)?.mappings ?? [];
  readonly dimensionColumns = this.mappings.filter(mapping => mapping.isDimension);
  readonly measureColumns = this.mappings.filter(mapping => mapping.isMeasure);
  readonly errorMessage = signal('');
  readonly isSaving = signal(false);
  readonly spec = signal<ReportSpecification>({
    title: 'New Report',
    theme: 'default',
    sections: []
  });

  readonly draggedIndex = signal<number | null>(null);

  addSection(type: ReportSection['type']): void {
    const columns = type === 'kpi'
      ? this.measureColumns.slice(0, 1)
      : type === 'chart'
        ? [...this.dimensionColumns.slice(0, 1), ...this.measureColumns.slice(0, 1)]
        : [];
    this.spec.update(s => ({
      ...s,
      sections: [...s.sections, { type, title: `${type.toUpperCase()} section`, dataPoints: columns.map(column => column.columnName), chartType: type === 'chart' ? 'bar' : undefined }]
    }));
  }

  setSectionColumns(index: number, event: Event): void {
    const selected = Array.from((event.target as HTMLSelectElement).selectedOptions, option => option.value);
    this.spec.update(spec => ({
      ...spec,
      sections: spec.sections.map((section, sectionIndex) =>
        sectionIndex === index ? { ...section, dataPoints: selected } : section
      )
    }));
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

  saveAndPreview(): void {
    if (this.isSaving()) return;
    this.isSaving.set(true);
    this.errorMessage.set('');
    this.reportService.create(this.spec()).subscribe({
      next: id => {
        this.isSaving.set(false);
        void this.router.navigate(['/preview'], { queryParams: { id } });
      },
      error: () => {
        this.isSaving.set(false);
        this.errorMessage.set('Could not save the report. Check the backend connection and try again.');
      }
    });
  }
}
