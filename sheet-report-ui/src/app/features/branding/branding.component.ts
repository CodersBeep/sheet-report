import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AuthService } from '../../core/auth/auth.service';
import { BrandingService } from '../../core/services/branding.service';
import { BrandingConfig } from '../../shared/models/report.models';

const MAX_LOGO_BYTES = 300 * 1024;

@Component({
  selector: 'app-branding',
  standalone: true,
  imports: [FormsModule],
  templateUrl: './branding.component.html',
  styleUrl: './branding.component.scss'
})
export class BrandingComponent implements OnInit {
  private readonly service = inject(BrandingService);
  private readonly auth = inject(AuthService);

  readonly fonts = [
    { label: 'Arial', value: 'Arial, sans-serif' }, { label: 'Helvetica', value: 'Helvetica, Arial, sans-serif' },
    { label: 'Verdana', value: 'Verdana, sans-serif' }, { label: 'Trebuchet MS', value: 'Trebuchet MS, sans-serif' },
    { label: 'Georgia', value: 'Georgia, serif' }, { label: 'Times New Roman', value: 'Times New Roman, serif' }
  ];
  readonly config = signal<BrandingConfig>({
    workspaceId: this.auth.workspaceId, logoUrl: '', primaryColor: '#2a56e8', secondaryColor: '#424242',
    fontFamily: 'Arial, sans-serif', themeName: 'light'
  });
  readonly status = signal<{ kind: 'ok' | 'error'; text: string } | null>(null);
  readonly saving = signal(false);

  ngOnInit(): void {
    this.service.get(this.config().workspaceId).subscribe({
      next: c => this.config.set({ ...this.config(), ...c, fontFamily: this.fonts.some(f => f.value === c.fontFamily) ? c.fontFamily : 'Arial, sans-serif' }),
      error: () => undefined
    });
  }

  patch(change: Partial<BrandingConfig>): void { this.config.update(c => ({ ...c, ...change })); this.status.set(null); }

  onLogo(event: Event): void {
    const file = (event.target as HTMLInputElement).files?.[0];
    (event.target as HTMLInputElement).value = '';
    if (!file) return;
    if (!['image/png', 'image/jpeg'].includes(file.type)) { this.status.set({ kind: 'error', text: 'Use a PNG or JPEG image.' }); return; }
    if (file.size > MAX_LOGO_BYTES) { this.status.set({ kind: 'error', text: 'The logo must be under 300 KB.' }); return; }
    const reader = new FileReader();
    reader.onload = () => this.patch({ logoUrl: String(reader.result) });
    reader.onerror = () => this.status.set({ kind: 'error', text: 'Could not read that file.' });
    reader.readAsDataURL(file);
  }

  save(): void {
    if (this.saving()) return;
    this.saving.set(true);
    this.status.set(null);
    this.service.save(this.config().workspaceId, this.config()).subscribe({
      next: () => { this.saving.set(false); this.status.set({ kind: 'ok', text: 'Saved. New reports will use these settings.' }); },
      error: e => { this.saving.set(false); this.status.set({ kind: 'error', text: e?.error?.message || e?.error?.error || 'Could not save. Is the server running?' }); }
    });
  }
}
