import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { PricingComponent } from '../pricing/pricing.component';
import { SiteFooterComponent } from '../legal/site-footer.component';

@Component({
  selector: 'app-landing',
  standalone: true,
  imports: [RouterLink, PricingComponent, SiteFooterComponent],
  templateUrl: './landing.component.html',
  styleUrl: './landing.component.scss'
})
export class LandingComponent {
  readonly steps = [
    { title: 'Upload your spreadsheet', text: 'Drop in an Excel or CSV file. We read it and show you what we found, including anything odd.' },
    { title: 'Confirm what the columns mean', text: 'Tell us which column is revenue and which is cost. We never guess at your numbers.' },
    { title: 'Download a client-ready PDF', text: 'Get KPIs, charts and a plain-English summary, with your colors and logo.' }
  ];

  readonly features = [
    { title: 'Numbers you can trust', text: 'Every figure is calculated from your data by code, not estimated by AI. Missing or non-numeric cells are listed on the report, never hidden.' },
    { title: 'Built for repeat reporting', text: 'Save a layout once and reuse it with next month\'s file. If a column is missing, we tell you which one.' },
    { title: 'Your brand, not ours', text: 'Add your logo, colors and font so reports look like they came from your firm.' },
    { title: 'Works with the files you have', text: 'Excel (.xlsx, .xls) and CSV, up to 10 MB and 10,000 rows. Dates, formulas and odd headers are handled and flagged.' },
    { title: 'Private by design', text: 'We do not keep your uploaded spreadsheet. We store the finished report and its figures, scoped to your workspace.' },
    { title: 'Letter-size PDFs', text: 'US Letter pages, dollar formatting and clean page breaks, ready to email or print.' }
  ];

  readonly faqs = [
    { q: 'How do I know the numbers are right?', a: 'Totals, margins and growth are computed directly from your cells using exact decimal math. Anything we skip, such as a blank or non-numeric cell, is called out on the report so nothing is silently dropped.' },
    { q: 'Does AI read my spreadsheet?', a: 'No. Reports are built by deterministic code. Your file is not sent to an AI service.' },
    { q: 'What happens to my file?', a: 'The spreadsheet is processed to build your report and is not stored afterward. The finished report, including its chart data, is saved in your workspace so you can reopen it.' },
    { q: 'Can I cancel any time?', a: 'Yes. Plans are month to month, and you can cancel from the billing page. You keep your saved reports and drop back to the Free plan.' },
    { q: 'What file sizes are supported?', a: 'Up to 10 MB and 10,000 data rows per file. Larger files are rejected with a clear message rather than quietly cut off.' }
  ];
}
