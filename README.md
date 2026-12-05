# SheetReport

SheetReport is a local prototype for turning CSV and Excel files into report specifications and PDFs. The product plan is in [ARCHITECTURE.md](ARCHITECTURE.md).

## Run locally

Install Docker Desktop, Java 21, Node.js, and npm. From this directory, start PostgreSQL with:

```bash
docker compose up -d db
```

Run the backend with the local development profile:

```bash
cd sheet-report-api
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

In another terminal, run the frontend:

```bash
cd sheet-report-ui
npm ci
npm start
```

Open http://localhost:4200/upload. The development profile permits unauthenticated API requests for local testing. The PDF worker needs its dependencies and Chromium installed before PDF downloads work:

```bash
cd sheet-report-pdf-worker
npm ci
npx playwright install chromium
```

Reports and templates currently use in-memory storage. The report preview and PDF do not yet calculate KPI values or render charts.
