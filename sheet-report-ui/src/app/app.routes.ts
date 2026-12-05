import { Routes } from '@angular/router';
import { authGuard, publicOnlyGuard } from './core/auth/auth.guard';

export const routes: Routes = [
  { path: '', pathMatch: 'full', canActivate: [publicOnlyGuard], loadComponent: () => import('./features/landing/landing.component').then(m => m.LandingComponent) },
  { path: 'pricing', redirectTo: '' },
  { path: 'forgot-password', loadComponent: () => import('./features/auth/forgot-password.component').then(m => m.ForgotPasswordComponent) },
  { path: 'reset-password', loadComponent: () => import('./features/auth/reset-password.component').then(m => m.ResetPasswordComponent) },
  { path: 'verify-email', loadComponent: () => import('./features/auth/verify-email.component').then(m => m.VerifyEmailComponent) },
  { path: 'terms', data: { kind: 'terms' }, loadComponent: () => import('./features/legal/legal.component').then(m => m.LegalComponent) },
  { path: 'privacy', data: { kind: 'privacy' }, loadComponent: () => import('./features/legal/legal.component').then(m => m.LegalComponent) },
  { path: 'billing', canActivate: [authGuard], loadComponent: () => import('./features/billing/billing.component').then(m => m.BillingComponent) },
  { path: 'login', loadComponent: () => import('./features/auth/login.component').then(m => m.LoginComponent) },
  { path: 'upload', canActivate: [authGuard], loadComponent: () => import('./features/data-upload/data-upload.component').then(m => m.DataUploadComponent) },
  { path: 'mapping', canActivate: [authGuard], loadComponent: () => import('./features/data-mapping/data-mapping.component').then(m => m.DataMappingComponent) },
  { path: 'builder', canActivate: [authGuard], loadComponent: () => import('./features/report-builder/report-builder.component').then(m => m.ReportBuilderComponent) },
  { path: 'preview', canActivate: [authGuard], loadComponent: () => import('./features/report-preview/report-preview.component').then(m => m.ReportPreviewComponent) },
  { path: 'branding', canActivate: [authGuard], loadComponent: () => import('./features/branding/branding.component').then(m => m.BrandingComponent) },
  { path: 'templates', canActivate: [authGuard], loadComponent: () => import('./features/templates/templates.component').then(m => m.TemplatesComponent) },
  { path: 'recurring', canActivate: [authGuard], loadComponent: () => import('./features/recurring/recurring-list.component').then(m => m.RecurringListComponent) },
  { path: 'recurring/:id', canActivate: [authGuard], loadComponent: () => import('./features/recurring/recurring-detail.component').then(m => m.RecurringDetailComponent) },
  { path: '**', redirectTo: '' }
];