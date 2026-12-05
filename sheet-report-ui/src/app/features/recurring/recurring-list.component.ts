import { Component, OnInit, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { RecurringService, RecurringSummary } from '../../core/services/recurring.service';
import { apiError } from '../../core/api-error';
import { ordinal } from './recurring-format';

@Component({
  selector: 'app-recurring-list',
  standalone: true,
  imports: [RouterLink, DatePipe],
  styleUrl: './recurring.scss',
  template: `
<div class="page">
  <header class="page-head">
    <h2>Monthly reports</h2>
    <p>Reports you send every month. Upload the new file and the same report is rebuilt, ready to send to your client.</p>
  </header>
  @if (error()) { <p class="alert" role="alert">{{ error() }}</p> }
  <div class="card">
    @if (loading()) { <p class="muted">Loading…</p> }
    @else if (items().length === 0) {
      <div class="empty">
        <p><strong>No monthly reports yet.</strong></p>
        <p class="muted">Build a report, then choose <em>Make it monthly</em> on its preview. Next month, upload the new file here and send it in one click.</p>
        <a routerLink="/upload" class="btn primary">Build a report</a>
      </div>
    } @else {
      <ul class="rows">
        @for (r of items(); track r.id) {
          <li>
            <div>
              <a [routerLink]="['/recurring', r.id]"><strong>{{ r.name }}</strong></a>
              <dl class="facts">
                <div><dt>Reports</dt><dd>{{ r.runs }}</dd></div>
                <div><dt>Last built</dt><dd>{{ r.lastRunAt ? (r.lastRunAt | date:'mediumDate') : 'Not yet' }}</dd></div>
                <div><dt>Sends to</dt><dd>@if (r.recipients.length) { {{ r.recipients.join(', ') }} } @else { <span class="marker">No one yet</span> }</dd></div>
                <div><dt>Reminder</dt><dd>{{ r.reminderDay ? 'The ' + ordinal(r.reminderDay) : 'Off' }}</dd></div>
              </dl>
            </div>
            <a class="btn sm" [routerLink]="['/recurring', r.id]">Open</a>
          </li>
        }
      </ul>
    }
  </div>
</div>`
})
export class RecurringListComponent implements OnInit {
  private readonly service = inject(RecurringService);
  readonly items = signal<RecurringSummary[]>([]);
  readonly loading = signal(true);
  readonly error = signal('');
  readonly ordinal = ordinal;

  ngOnInit(): void {
    this.service.list().subscribe({
      next: list => { this.items.set(list); this.loading.set(false); },
      error: e => { this.error.set(apiError(e, 'Could not load your monthly reports.')); this.loading.set(false); }
    });
  }
}
