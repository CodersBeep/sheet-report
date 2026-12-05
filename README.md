# SheetReport

SheetReport turns CSV and Excel files into verified KPIs, charts and branded PDF reports. The product plan is in [ARCHITECTURE.md](ARCHITECTURE.md).

## Run locally

You need Java 21, Node.js and npm, a PostgreSQL 16 database, and Google Chrome (used to render PDFs).

**1. Database.** With Docker: `docker compose up -d db`. Without Docker, any PostgreSQL 16 works. Create a database `sheetreport` with user `devuser` / password `devpassword`, or point the API at yours:

```bash
export SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/sheetreport
```

**2. API** (applies the database migrations on start):

```bash
cd sheet-report-api
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

**3. Web app:**

```bash
cd sheet-report-ui
npm ci
npm start
```

Open http://localhost:4200 and create an account.

**4. PDF worker.** Install its packages once:

```bash
cd sheet-report-pdf-worker
npm ci
```

PDFs are rendered with an installed Google Chrome (or Microsoft Edge). If neither is installed, run `npx playwright install chromium` in this folder. If no browser is found, an export fails with a message saying so.

## What it does

Upload a file, confirm what each column means, choose which columns are revenue and cost, build a report, preview it, and export a PDF. Every number is calculated from your data; skipped or odd cells are listed as warnings on the report. Layouts can be saved as templates, and past reports reopened from Templates & history.

## Monthly reports

On a report's preview, **Make it monthly** saves its setup (layout, period and currency settings, notes; never the numbers) with the client's email addresses and an optional reminder day (1st to 28th). Monthly reports are listed under the account menu. On a monthly report's page, **Upload new data** rebuilds the same report from the next file; the file must have every column the layout uses, and the page lists them. **Send to client** on any saved report emails its PDF to each address, with replies going to the account owner. Each send is recorded and shown in the report's history.

Reminders go out once on the chosen day (the scheduler runs hourly; `APP_REMINDERS_CRON` changes that, `APP_REMINDERS_ENABLED=false` turns it off). Sending needs a mail server (see below) and a verified email, and is limited to 20 sends an hour per workspace and 10 recipients per report.

## Email (verification and password reset)

New accounts must verify their email before creating reports, and anyone can reset a forgotten password by email. Links are single-use, verification links last 24 hours, reset links last 1 hour, and a reset signs out every existing session.

Without a mail server the app still runs, but no email is delivered. In development (the `dev` profile) the links are printed to the API console instead, and email verification is not enforced. To send real email, set:

- `SPRING_MAIL_HOST`, `SPRING_MAIL_PORT`, `SPRING_MAIL_USERNAME`, `SPRING_MAIL_PASSWORD`: your SMTP provider (for example Amazon SES, Postmark or SendGrid SMTP).
- `APP_MAIL_FROM`: the sender, e.g. `SheetReport <no-reply@yourdomain.com>`. Use a domain you have set up SPF, DKIM and DMARC for, or messages will land in spam.
- `APP_PUBLIC_URL`: the web app's address, used in the links.
- `APP_REQUIRE_VERIFIED_EMAIL=false` only if you want to turn the verification requirement off.

## Plans and billing

Plans (Free 3 reports a month, Pro $9 for 50, Business $29 for 250) are defined in `sheet-report-api/.../billing/Plan.java` and enforced on the server; the pricing page reads them from the API. Free-plan PDFs carry a "Made with SheetReport" footer. PDFs are US Letter size with US number formatting.

Payments use Stripe Checkout, and the app runs without Stripe: Upgrade then says paid plans are not open yet. To turn billing on:

1. In Stripe, create two recurring monthly prices (Pro $9, Business $29) and note their price IDs.
2. Add a webhook endpoint at `https://<your-api>/api/billing/webhook` for `checkout.session.completed`, `customer.subscription.updated` and `customer.subscription.deleted`.
3. Set `STRIPE_SECRET_KEY`, `STRIPE_WEBHOOK_SECRET`, `STRIPE_PRICE_PRO`, `STRIPE_PRICE_BUSINESS`, and `APP_PUBLIC_URL` (the web app's address). Start with Stripe's test keys.

## Limits

Uploads: `.csv`, `.xlsx`, `.xls`, up to 10 MB, 10,000 data rows and 100 columns. Larger files are rejected rather than truncated. Password-protected and macro-enabled workbooks are rejected. Only the first sheet is read.

## Accounts and security

Sign-in uses email and password with short-lived (12 hour) tokens. Every request is scoped to the signed-in user's workspace, and other workspaces' data returns "not found". Production settings, set through the environment:

- `APP_AUTH_JWT_SECRET`: at least 32 random characters. Without it, a random key is used and everyone is signed out on restart. The `dev` profile uses a fixed development key: never run it in production.
- `APP_CORS_ALLOWED_ORIGINS`: the origin of the web app.
- `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`.

## Not built yet

S3-compatible storage for generated PDFs (they are written to `sheet-report-api/data/exports`), OAuth/OIDC sign-in, team members per workspace, and deployment configuration.

## Tests

```bash
cd sheet-report-api && ./mvnw test
cd sheet-report-ui && npx ng test --watch=false
```
