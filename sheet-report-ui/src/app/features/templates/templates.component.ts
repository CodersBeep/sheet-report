import { Component, OnInit, inject, signal } from '@angular/core';
import { CommonModule, DatePipe } from '@angular/common';
import { Router, RouterLink } from '@angular/router';
import { ReportSummary, SavedTemplate, TemplateService } from '../../core/services/template.service';
import { WorkflowStore } from '../../core/services/workflow.store';

@Component({
  selector: 'app-templates',
  standalone: true,
  imports: [CommonModule, RouterLink, DatePipe],
  templateUrl: './templates.component.html',
  styleUrl: './templates.component.scss'
})
export class TemplatesComponent implements OnInit {
  private readonly service = inject(TemplateService);
  private readonly store = inject(WorkflowStore);
  private readonly router = inject(Router);
  readonly templates = signal<SavedTemplate[]>([]);
  readonly reports = signal<ReportSummary[]>([]);
  readonly error = signal('');
  readonly hasDataset = !!this.store.dataset;

  ngOnInit(): void {
    this.service.list().subscribe({ next: t => this.templates.set(t), error: () => this.error.set('Could not reach the server.') });
    this.service.reports().subscribe({ next: r => this.reports.set(r), error: () => this.error.set('Could not reach the server.') });
  }

  use(t: SavedTemplate): void {
    this.store.template = t.layout.sections;
    void this.router.navigate([this.store.mappings.length ? '/builder' : this.hasDataset ? '/mapping' : '/upload']);
  }

  remove(t: SavedTemplate): void {
    this.service.remove(t.id).subscribe(() => this.templates.update(list => list.filter(x => x.id !== t.id)));
  }
}
