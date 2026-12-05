import { Component, OnInit, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { switchMap } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { IngestionService } from '../../core/services/ingestion.service';
import { RecurringDetail, RecurringService, parseEmails } from '../../core/services/recurring.service';
import { apiError } from '../../core/api-error';
import { formatPeriod } from '../../shared/format';
import { REMINDER_DAYS, ordinal } from './recurring-format';

const ACCEPTED = ['.csv', '.xlsx', '.xls'];
const MAX_BYTES = 10 * 1024 * 1024;

@Component({
  selector: 'app-recurring-detail',
  standalone: true,
  imports: [RouterLink, DatePipe, FormsModule],
  styleUrl: './recurring.scss',
  template: `
<div class="page">
  <p><a routerLink="/recurring" class="muted">← Monthly reports</a></p>
  @if (error()) { <p class="alert" role="alert">{{ error() }}</p> }
  @if (detail(); as d) {
    <header class="page-head head-row">
      <div>
        <h2>{{ d.name }}</h2>
        <p>Upload this period's file. The report is rebuilt with the same layout, and you can check it before sending.</p>
      </div>
      <label class="btn primary" [class.disabled]="running()">
        {{ running() ? status() : 'Upload new data' }}
        <input type="file" [accept]="accepted" (change)="onFile($event)" [disabled]="running()" hidden />
      </label>
    </header>

    <div class="card">
      <h3>The new file needs these columns</h3>
      <ul class="chips">@for (c of d.requiredColumns; track c) { <li>{{ c }}</li> }</ul>
      <p class="muted">CSV or Excel, up to 10 MB. Extra columns are fine; the names must match exactly.</p>
    </div>

    <div class="card">
      <h3>Reports</h3>
      @if (d.history.length === 0) { <p class="muted">No reports yet. Upload a file to build the first one.</p> }
      @else {
        <ul class="rows">
          @for (h of d.history; track h.id) {
            <li>
              <div>
                <strong>{{ period(h.periodStart, h.periodEnd) || h.title }}</strong>
                <small>Built {{ h.createdAt | date:'medium' }}
                  @if (h.lastDelivery; as s) {
                    · @if (s.status === 'SENT') { sent {{ s.sentAt | date:'mediumDate' }} to {{ s.recipients.join(', ') }} }
                      @else if (s.status === 'PENDING') { sending to {{ s.recipients.join(', ') }}… }
                      @else { not sent: {{ s.errorMessage }} }
                  }
                </small>
              </div>
              <span class="actions">
                @if (h.lastDelivery; as s) { <span class="status" [class]="'status ' + s.status">{{ label(s.status) }}</span> }
                <a class="btn sm" [routerLink]="['/preview']" [queryParams]="{ id: h.id }">Open</a>
              </span>
            </li>
          }
        </ul>
      }
    </div>

    <form class="card form" (ngSubmit)="save()">
      <h3>Settings</h3>
      <label class="field">Name
        <input name="name" [(ngModel)]="name" maxlength="255" required />
      </label>
      <label class="field">Send to <span class="hint">Your client's email addresses, separated by commas. Up to 10.</span>
        <textarea name="recipients" rows="2" [(ngModel)]="recipients" placeholder="ap@client.com, cfo@client.com"></textarea>
      </label>
      <label class="field">Reminder <span class="hint">We email you on this day to upload the new file.</span>
        <select name="reminder" [(ngModel)]="reminderDay">
          <option [ngValue]="null">No reminder</option>
          @for (d of days; track d) { <option [ngValue]="d">The {{ ordinal(d) }} of each month</option> }
        </select>
      </label>
      @if (saved()) { <p class="notice" role="status">{{ saved() }}</p> }
      <div class="actions">
        <button class="btn primary" type="submit" [disabled]="saving()">{{ saving() ? 'Saving…' : 'Save settings' }}</button>
      </div>
    </form>

    <div class="card">
      <h3>Stop this monthly report</h3>
      <p class="muted">Reports already built stay in Templates &amp; history.</p>
      <div class="danger-zone">
        @if (!confirmDelete()) { <button type="button" class="btn ghost" (click)="confirmDelete.set(true)">Delete monthly report</button> }
        @else {
          <span>Delete “{{ d.name }}”? Reminders stop and it can't be undone.</span>
          <button type="button" class="btn danger" (click)="remove()">Yes, delete</button>
          <button type="button" class="btn ghost" (click)="confirmDelete.set(false)">Cancel</button>
        }
      </div>
    </div>
  } @else if (!error()) { <p class="muted">Loading…</p> }
</div>`
})
export class RecurringDetailComponent implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly service = inject(RecurringService);
  private readonly ingestion = inject(IngestionService);
  private readonly auth = inject(AuthService);

  readonly detail = signal<RecurringDetail | null>(null);
  readonly error = signal('');
  readonly running = signal(false);
  readonly status = signal('');
  readonly saving = signal(false);
  readonly saved = signal('');
  readonly confirmDelete = signal(false);
  readonly accepted = ACCEPTED.join(',');
  readonly days = REMINDER_DAYS;
  readonly ordinal = ordinal;

  name = '';
  recipients = '';
  reminderDay: number | null = null;

  private get id(): string { return this.route.snapshot.paramMap.get('id') ?? ''; }

  ngOnInit(): void {
    this.service.get(this.id).subscribe({
      next: d => this.load(d),
      error: e => this.error.set(apiError(e, 'Could not load this monthly report.'))
    });
  }

  private load(d: RecurringDetail): void {
    this.detail.set(d);
    this.name = d.name;
    this.recipients = d.recipients.join(', ');
    this.reminderDay = d.reminderDay ?? null;
  }

  period(start?: string, end?: string): string { return formatPeriod(start, end); }
  label(status: string): string { return status === 'SENT' ? 'Sent' : status === 'PENDING' ? 'Sending' : 'Not sent'; }

  onFile(event: Event): void {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    input.value = '';
    if (!file || this.running()) return;
    this.error.set('');
    if (!ACCEPTED.some(ext => file.name.toLowerCase().endsWith(ext))) { this.error.set('Upload a CSV or Excel (.xlsx, .xls) file.'); return; }
    if (file.size === 0) { this.error.set('This file is empty.'); return; }
    if (file.size > MAX_BYTES) { this.error.set('This file is over the 10 MB limit.'); return; }
    this.running.set(true);
    this.status.set('Uploading…');
    this.ingestion.uploadDataset(this.auth.workspaceId, file).pipe(
      switchMap(upload => { this.status.set('Building report…'); return this.service.run(this.id, upload.rows); })
    ).subscribe({
      next: r => void this.router.navigate(['/preview'], { queryParams: { id: r.reportId } }),
      error: e => {
        this.running.set(false);
        this.error.set(apiError(e, 'Could not build the report from this file.'));
      }
    });
  }

  save(): void {
    this.saving.set(true);
    this.saved.set('');
    this.error.set('');
    this.service.update(this.id, { name: this.name, recipients: parseEmails(this.recipients), reminderDay: this.reminderDay }).subscribe({
      next: d => { this.load(d); this.saving.set(false); this.saved.set('Settings saved.'); },
      error: e => { this.saving.set(false); this.error.set(apiError(e, 'Could not save the settings.')); }
    });
  }

  remove(): void {
    this.service.remove(this.id).subscribe({
      next: () => void this.router.navigate(['/recurring']),
      error: e => { this.confirmDelete.set(false); this.error.set(apiError(e, 'Could not delete this monthly report.')); }
    });
  }
}
