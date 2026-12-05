import { Component, signal, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { BrandingService } from '../../core/services/branding.service';
import { BrandingConfig } from '../../shared/models/report.models';

@Component({
  selector: 'app-branding',
  standalone: true,
  imports: [CommonModule, FormsModule],
  templateUrl: './branding.component.html',
  styleUrl: './branding.component.scss'
})
export class BrandingComponent {
  private readonly service = inject(BrandingService);
  readonly config = signal<BrandingConfig>({
    workspaceId: '00000000-0000-0000-0000-000000000000',
    logoUrl: '',
    primaryColor: '#1976d2',
    secondaryColor: '#424242',
    fontFamily: 'Roboto, sans-serif',
    themeName: 'light'
  });

  save(): void {
    this.service.save(this.config().workspaceId, this.config()).subscribe();
  }
}