import { Routes } from '@angular/router';

export const routes: Routes = [
  { path: '', redirectTo: 'upload', pathMatch: 'full' },
  { path: 'upload', loadComponent: () => import('./features/data-upload/data-upload.component').then(m => m.DataUploadComponent) },
  { path: 'mapping', loadComponent: () => import('./features/data-mapping/data-mapping.component').then(m => m.DataMappingComponent) },
  { path: 'builder', loadComponent: () => import('./features/report-builder/report-builder.component').then(m => m.ReportBuilderComponent) },
  { path: 'preview', loadComponent: () => import('./features/report-preview/report-preview.component').then(m => m.ReportPreviewComponent) },
  { path: 'branding', loadComponent: () => import('./features/branding/branding.component').then(m => m.BrandingComponent) },
  { path: 'templates', loadComponent: () => import('./features/templates/templates.component').then(m => m.TemplatesComponent) },
  { path: '**', redirectTo: 'upload' }
];