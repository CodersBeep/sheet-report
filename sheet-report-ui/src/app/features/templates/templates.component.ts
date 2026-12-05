import { Component, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { TemplateDefinition } from '../../shared/models/report.models';

@Component({
  selector: 'app-templates',
  standalone: true,
  imports: [CommonModule, FormsModule],
  templateUrl: './templates.component.html',
  styleUrl: './templates.component.scss'
})
export class TemplatesComponent {
  readonly templates = signal<TemplateDefinition[]>([]);
  readonly name = signal('');

  saveTemplate(spec: any): void {
    const t: TemplateDefinition = { id: crypto.randomUUID(), name: this.name(), spec };
    this.templates.update(ts => [...ts, t]);
  }

  loadTemplate(id: string): TemplateDefinition | undefined {
    return this.templates().find(t => t.id === id);
  }
}