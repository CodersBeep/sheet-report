# What's remaining

Status as of 2026-12-05. Phase 1 (report quality) is merged to `main`. Below is what is left before SheetReport can be sold, in the order we plan to do it.

## Phase 1: finish and verify report quality

Phase 1 was written by five parallel agents and merged without a final test run, so it is not verified yet.

- [ ] Run the full test suites on `main`: `./mvnw test` in `sheet-report-api` and `npx ng test --watch=false` in `sheet-report-ui`. The preview and analytics work was merged after the last combined run.
- [ ] Retest the 240-row invoice file end to end in the browser. Confirm that:
  - the chart groups by month instead of plotting every row;
  - growth is first month to last month, not the old −62.5% row-order figure;
  - Hours and Amount are in separate charts;
  - the report states its period, shows a comparison with the previous period, and has a meaningful summary.
- [ ] Export a PDF through the Chrome worker and check page breaks, chart sizing and tables that run across pages. This has never been done for the new sections.
- [ ] **Bug:** saved templates lose the new settings. `core/services/template.service.ts` strips `groupBy`, `measures`, `topN`, `compare` and `text` when saving.
- [ ] **Bug:** a grouped chart with no `topN` and hundreds of categories draws as one very tall chart. Cap it or apply a default top N.
- [ ] Check the agents' judgement calls against the contract (`docs/phase1-report-contract.md`):
  - growth divides by the first bucket's absolute value;
  - totals include rows whose dates can't be read;
  - a whole date column is read day-first once any value has a first number above 12;
  - the summary uses the report currency, so a report set to INR reads "INR 400,000".
- [ ] Decide what happens when `templates()` fails in the builder. Today it shows no cards and no error.

## Phase 2: make the product's claims true

The landing, pricing and legal pages promise things that are not built yet. Build each one or remove the claim.

- [ ] "Plain-English summary": check that the new template summary lives up to the wording, or reword the claim.
- [ ] Pro "advanced templates" perk: define how Pro templates differ from Free, or drop the claim.
- [x] Business "client roster": built as "one report per client" on monthly reports (split by a column, each client has its own emails, "Send to all clients"). Business plan only; one upload counts as one report. Check the pricing-page wording matches.
- [ ] Privacy page: put in a real contact address and build the data-deletion process it promises (account and data deletion).
- [ ] Settings page: profile, password change, workspace name, branding, and account deletion.
- [ ] Sharing a report (link or email), if it stays on the pricing page.
- [ ] Google Sheets import: planned for V3 in ARCHITECTURE.md. Remove any current claim until it is built.
- [ ] SEO basics for the public pages: titles, meta descriptions, Open Graph tags, sitemap, robots.txt.

## Phase 3: launch setup

- [ ] Deploy: Docker images, a VPS, a TLS reverse proxy and a domain.
- [ ] Production settings: `APP_AUTH_JWT_SECRET`, `APP_CORS_ALLOWED_ORIGINS`, database credentials, `APP_PUBLIC_URL`.
- [ ] Email: an SMTP provider (SES, Postmark or SendGrid) and SPF, DKIM and DMARC for the sending domain.
- [ ] Stripe: create the live prices, register the webhook, and run a test-mode checkout end to end first.
- [ ] Storage: move generated PDFs from `sheet-report-api/data/exports` to S3-compatible private storage, with short-lived signed downloads.
- [ ] Legal: final Terms and Privacy text, which is still a draft.
- [ ] Ops: backups, error monitoring and a retention policy.

## Phase 4: validate with users

- [ ] Run ten varied, representative spreadsheets through the app (ARCHITECTURE.md acceptance criteria).
- [ ] Find five paying beta customers. Measure time saved, repeat use, export success and conversion to paid plans.

## Later (not needed for launch)

- OAuth/OIDC sign-in
- Team members per workspace
- AI-written summaries, optional and on verified metrics only
- Scheduled delivery, Google Sheets and live dashboards (ARCHITECTURE.md V3–V4)
