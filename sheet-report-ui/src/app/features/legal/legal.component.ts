import { Component, inject } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import { SiteFooterComponent } from './site-footer.component';

interface Doc { title: string; sections: { h: string; p: string }[]; }

const TERMS: Doc = {
  title: 'Terms of Service',
  sections: [
    { h: 'Using SheetReport', p: 'SheetReport turns spreadsheets you upload into reports. You are responsible for the data you upload and for checking that reports are correct before relying on them or sharing them with clients.' },
    { h: 'Your content', p: 'You keep ownership of your data and reports. You give us permission to process them only to provide the service to you.' },
    { h: 'Plans and billing', p: 'Paid plans renew monthly until cancelled. You can cancel at any time from the billing page; your plan then ends at the close of the paid period. Usage limits apply per calendar month (UTC).' },
    { h: 'Acceptable use', p: 'Do not upload data you have no right to use, attempt to access other accounts, or misuse the service in ways that harm others or the platform.' },
    { h: 'Availability and liability', p: 'The service is provided as is. To the extent the law allows, we are not liable for indirect losses arising from its use. Reports are tools to support your work, not financial, tax or legal advice.' }
  ]
};

const PRIVACY: Doc = {
  title: 'Privacy Policy',
  sections: [
    { h: 'What we collect', p: 'Your email address, name and password (stored as a one-way hash), the reports you create, your templates and branding settings, and basic usage counts needed to apply plan limits.' },
    { h: 'Your spreadsheets', p: 'An uploaded spreadsheet is processed to build your report and is not stored afterward. The finished report, which includes the figures and chart data it displays, is saved in your workspace.' },
    { h: 'How we use it', p: 'To run the service, apply plan limits, and send essential account messages. We do not sell your data and we do not send your files to AI services.' },
    { h: 'Payments', p: 'Card payments are handled by Stripe. We never see or store your card number.' },
    { h: 'Your choices', p: 'You can ask us to delete your account and its reports. Contact us using the address on the site.' }
  ]
};

@Component({
  selector: 'app-legal',
  standalone: true,
  imports: [SiteFooterComponent],
  template: `
    <article class="doc">
      <h1>{{ doc.title }}</h1>
      <p class="draft" role="note">Draft for review. This placeholder text has not been reviewed by a lawyer and should be replaced before launch.</p>
      @for (s of doc.sections; track s.h) { <h2>{{ s.h }}</h2><p>{{ s.p }}</p> }
    </article>
    <app-site-footer />`,
  styles: `
    .doc { max-width: 720px; margin: 1rem auto 3rem; line-height: 1.7; } h1 { margin-bottom: .5rem; } h2 { font-size: 1.1rem; margin: 1.75rem 0 .25rem; } p { color: var(--text-2); margin: 0; }
    .draft { background: color-mix(in srgb, #f2a600 16%, transparent); color: var(--text); padding: .6rem .9rem; border-radius: 8px; font-size: .85rem; margin: .75rem 0 1rem; }`
})
export class LegalComponent {
  readonly doc: Doc = inject(ActivatedRoute).snapshot.data['kind'] === 'privacy' ? PRIVACY : TERMS;
}
