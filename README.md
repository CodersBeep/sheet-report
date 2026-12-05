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

## Limits

Uploads: `.csv`, `.xlsx`, `.xls`, up to 10 MB, 10,000 data rows and 100 columns. Larger files are rejected rather than truncated. Password-protected and macro-enabled workbooks are rejected. Only the first sheet is read.

## Accounts and security

Sign-in uses email and password with short-lived (12 hour) tokens. Every request is scoped to the signed-in user's workspace, and other workspaces' data returns "not found". Production settings, set through the environment:

- `APP_AUTH_JWT_SECRET`: at least 32 random characters. Without it, a random key is used and everyone is signed out on restart. The `dev` profile uses a fixed development key: never run it in production.
- `APP_CORS_ALLOWED_ORIGINS`: the origin of the web app.
- `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`.

## Not built yet

Billing and usage limits, S3-compatible storage for generated PDFs (they are written to `sheet-report-api/data/exports`), OAuth/OIDC sign-in, password reset and email verification, team members per workspace, and deployment configuration.

## Tests

```bash
cd sheet-report-api && ./mvnw test
cd sheet-report-ui && npx ng test --watch=false
```
