import { Injectable, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { API_URL } from '../api';

export type PlanId = 'FREE' | 'PRO' | 'BUSINESS';
export interface Usage { plan: PlanId; planLabel: string; used: number; limit: number; watermark: boolean; resetsOn: string; }
export interface PlanInfo { id: PlanId; label: string; priceCentsPerMonth: number; reportsPerMonth: number; watermark: boolean; }
export interface PlansResponse { plans: PlanInfo[]; billingEnabled: boolean; }

@Injectable({ providedIn: 'root' })
export class BillingService {
  private readonly http = inject(HttpClient);
  private readonly _usage = signal<Usage | null>(null);
  readonly usage = this._usage.asReadonly();

  refreshUsage(): void {
    this.http.get<Usage>(`${API_URL}/billing/usage`).subscribe({ next: u => this._usage.set(u), error: () => undefined });
  }

  clear(): void { this._usage.set(null); }

  plans(): Observable<PlansResponse> { return this.http.get<PlansResponse>(`${API_URL}/billing/plans`); }
  checkout(plan: PlanId): Observable<{ url: string }> { return this.http.post<{ url: string }>(`${API_URL}/billing/checkout`, { plan }); }
  portal(): Observable<{ url: string }> { return this.http.post<{ url: string }>(`${API_URL}/billing/portal`, {}); }
}
