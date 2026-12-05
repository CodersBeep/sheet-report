import { Component, OnInit, signal, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { AuthService } from '../../core/auth/auth.service';
import { BrandingService } from '../../core/services/branding.service';
import { BrandingConfig } from '../../shared/models/report.models';

@Component({
  selector: 'app-branding',
  standalone: true,
  imports: [CommonModule, FormsModule],
  templateUrl: './branding.component.html',
  styleUrl: './branding.component.scss'
})
export class BrandingComponent implements OnInit {
  private readonly service = inject(BrandingService);
  readonly config = signal<BrandingConfig>({
    workspaceId: inject(AuthService).workspaceId,
    logoUrl: '',
    primaryColor: '#1976d2',
    secondaryColor: '#424242',
    fontFamily: 'Roboto, sans-serif',
    themeName: 'light'
  });

  readonly status = signal('');

  ngOnInit(): void {
    this.service.get(this.config().workspaceId).subscribe({ next: c => this.config.set({ ...this.config(), ...c }), error: () => {} });
  }

  save(): void {
    this.status.set('');
    this.service.save(this.config().workspaceId, this.config()).subscribe({
      next: () => this.status.set('Saved.'),
      error: () => this.status.set('Could not save. Is the server running?')
    });
  }
}