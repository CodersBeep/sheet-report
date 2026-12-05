# What's remaining

Status as of 2026-12-05 (updated after the monthly-reports, client-split, restyle and PDF-prototype work). Below is what is left before SheetReport can be sold.

**Plan from here:** no new features until real buyers ask for them. Two tracks run in parallel: validate with buyers (only the owner can do this) and get the app able to take money. Everything else waits for what buyers say.

## Track A: validate with buyers (now)

Nobody outside the project has used the app yet. This decides what gets built next.

- [ ] Pick one niche to start with. Proposed: bookkeepers and small accounting firms who send clients a monthly report from spreadsheets or PDF statements.
- [ ] Talk to ten of them. Ask how they make monthly client reports today, how long it takes, what they start from (Excel, PDF statements, Xero/QuickBooks) and what is most annoying. Ask before pitching.
- [ ] Show a two-minute demo (upload → split by client → send) and ask what they would pay.
- [ ] Collect a real file from each: their spreadsheets and PDF statements, to test the PDF reader on real exports.
- [ ] Onboard three to five as paying beta customers, set up by hand, charged from the first month. Measure time saved, repeat monthly use, export success and conversion.
- [ ] Revisit pricing with what they say. Business at $29 for 250 reports with per-client sending is probably too cheap; tools for accountants often price per client.

## Track B: launch setup (can take money)

- [x] Deployment-ready: Docker images, production Compose file with Caddy (automatic HTTPS), production profile that refuses unsafe defaults, backups script. See `docs/DEPLOY.md`. Tested locally end to end, including PDF export in the container.
- [ ] Pick a VPS and a domain, fill in `.env`, and run it (`docs/DEPLOY.md`).
- [ ] Email: an SMTP provider (SES, Postmark or SendGrid) and SPF, DKIM and DMARC for the sending domain. Until then, emails (reports, reminders, verification) only go to the API log in dev.
- [ ] Stripe: run a test-mode checkout end to end first (never done), then create the live prices and register the webhook.
- [ ] Storage: move generated PDFs from `sheet-report-api/data/exports` to S3-compatible private storage, with short-lived signed downloads.
- [ ] Legal: final Terms and Privacy text, which is still a draft. Put a real contact address on the Privacy page.
- [ ] Account and data deletion, as the Privacy page promises.
- [ ] Ops: backups, error monitoring and a retention policy.

## Make the product's claims true

The landing, pricing and legal pages must not promise what isn't built. Build each one or remove the claim.

- [ ] "Plain-English summary": check that the computed summary lives up to the wording, or reword the claim.
- [ ] Pro "advanced templates" perk: define how Pro templates differ from Free, or drop the claim.
- [x] Business "client roster": built as "one report per client" on monthly reports. Check the pricing-page wording matches.
- [ ] Settings page: profile, password change, workspace name, branding, and account deletion.
- [ ] Sharing a report (link or email), if it stays on the pricing page. ("Send to client" by email exists on monthly reports.)
- [ ] Google Sheets import: not built. Remove any current claim.
- [ ] PDF import: don't claim it on the landing page until real PDFs have been tested (see below).
- [ ] SEO basics for the public pages: titles, meta descriptions, Open Graph tags, sitemap, robots.txt.

## Report quality: open items

- [ ] Export a PDF through the Chrome worker and check page breaks, chart sizing and tables that run across pages, including the monthly-report and client-report pages. PDFs are generated and emailed (checked: a 145 KB attachment), but page breaks have not been reviewed.
- [ ] Check the remaining judgement calls against `docs/phase1-report-contract.md`:
  - growth divides by the first bucket's absolute value;
  - totals include rows whose dates can't be read;
  - a whole date column is read day-first once any value has a first number above 12;
  - the summary uses the report currency, so a report set to INR reads "INR 400,000".
- [ ] Decide what happens when `templates()` fails in the builder. Today it shows no cards and no error.
- [ ] On a grouped chart with many categories, the "Other" bar dwarfs the 12 named bars.
- [ ] The undated-rows and blank-cell warnings repeat under every section. On a bank statement, blanks in "Paid out" are normal (that row is money in), so the warning is noise there.
- [ ] A period chart set to "bar" still draws as a line.
- [ ] Monthly-report reminders use the server's time zone, not the owner's.
- [ ] After "Send to all clients", a client's status shows "Sending" until the page is reloaded.
- [ ] The "Preview" step in the header isn't marked as the current step on the preview page.
- [ ] Hand-tune the screens that only got the shared restyle: map columns, builder, branding, billing, templates and sign-in. Check the layout at phone width (not yet checked).

## PDF import (prototype on branch `feature/pdf-import`, not merged)

Text-based PDFs are read on upload (Tabula, PDFBox 2.0.37). Three generated test PDFs read with every cell correct: a bank statement without grid lines, a ruled invoice export and a supplier statement with wrapped lines, footers and a totals row. A report built from the bank statement matched the source totals exactly.

- [ ] Test on real PDFs collected from buyers (Track A). Merge only after that.
- [ ] Monthly reports: accept next month's PDF the same way as a CSV, if its layout matches.
- [ ] More than one table in a PDF: today only the main table is read.
- [ ] Later, Business plan: scanned or photographed PDFs, read by Claude from the page image, with every figure checked before use.

## Done since the last update

- [x] Full test suites run on `main`: 172 backend and 56 UI tests pass (182 backend on `feature/pdf-import`).
- [x] The 240-row invoice file retested end to end in the browser: grouping by month, growth, separate Hours and Amount charts, period, comparison and summary.
- [x] Saved templates keep the new settings (`groupBy`, `measures`, `topN`, `compare`, `text`).
- [x] Grouped charts are capped at the 12 largest groups plus "Other", with a warning.
- [x] An incomplete latest period is compared with the same stretch of the previous one (Jul 1–Aug 19 vs Apr 1–May 19).
- [x] Currency only on money columns; money shows with two decimals or none.
- [x] Monthly reports: "Make it monthly", upload new data to rebuild with the same layout, required-column check, "Send to client" (PDF by email, replies to the owner), monthly reminders. Migration V9.
- [x] One report per client: split an upload by a column, each client with their own emails, "Send to all clients". Business plan only; an upload counts as one report. Migration V10.
- [x] Titles follow the period with a `{period}` placeholder ("Invoices Jan–Sep 2026"); monthly reports swap a written-in period for it.
- [x] Summary line reads "Revenue for Sep 1–28, 2026 was $153,271.64, up 5% from $145,973 for Aug 1–28, 2026."
- [x] UI restyle ("ledger & highlighter"): new palette, Public Sans, ruled sections, a highlighter for the current step and items that need action, retuned dark mode.
- [x] Non-money files (tested on a country-index Excel of scores): a Year column or one value on every row is a category, not an amount; the suggestion picks a "Total"-like column and averages scores; no currency unless a money column exists; no "Other" bar or "share of total" for averages and scores; Country/Region/City are recognised as locations; acronyms such as "SKU" keep their capitals in the summary.
- [x] Dates with month names (01 Sep 2026, Sep 1, 2026) are read, and "Paid out"/"Paid in" are no longer guessed to be IDs (on `feature/pdf-import`).

## Later (only if buyers ask)

- Xero and QuickBooks connections
- Google Sheets import, live dashboards
- AI-written summaries, optional and on verified metrics only
- An "items needing attention" table section and a "Generated on" date
- OAuth/OIDC sign-in, team members per workspace
