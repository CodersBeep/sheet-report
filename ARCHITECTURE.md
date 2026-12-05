# SheetReport — Product and Technical Architecture

> Working name; availability not checked. Proposed architecture for a solo-developer, web-first SaaS. Pricing, timelines and demand remain unvalidated.

## 1. Product vision

Turn business spreadsheets into accurate, professional, branded reports in seconds. Target accountants, consultants, agencies and small businesses that repeatedly prepare spreadsheet-based reports.

User journey: upload Excel/CSV → inspect data → confirm column mappings → generate KPIs and charts → customize branding and layout → preview → export PDF → reuse configuration with next month's data.

## 2. Architecture

Start with a modular monolith, not microservices. Isolate resource-intensive PDF rendering in a worker.

```mermaid
flowchart TD
    UI[Angular frontend] --> API[Spring Boot REST API]
    API --> ING[Ingestion and profiling]
    ING --> ANA[Deterministic analytics engine]
    ANA --> REP[Report composition]
    API --> DB[(PostgreSQL)]
    API --> OBJ[(Private object storage)]
    REP --> JOB[Persistent job queue]
    JOB --> PDF[Playwright Chromium worker]
    PDF --> OBJ
    REP -. Optional summaries .-> AI[LLM provider]
```

## 3. Technology stack

| Layer | Technology |
|---|---|
| Frontend | Angular 21, standalone components, Signals, OnPush |
| UI | PrimeNG, Tailwind CSS |
| Charts | Apache ECharts |
| Backend | Java 21, Spring Boot |
| Spreadsheet parsing | Apache POI, Apache Commons CSV |
| Database | PostgreSQL, JSONB, Flyway migrations |
| Storage | S3-compatible private object storage, e.g. Cloudflare R2 |
| Background jobs | PostgreSQL-backed persistent queue |
| PDF | Playwright and Chromium |
| Authentication | Spring Security, OAuth/OIDC |
| Billing | Razorpay or suitable global payment provider |
| Deployment | Docker, VPS, TLS reverse proxy |
| AI | Optional provider-independent integration |

## 4. Report generation pipeline

1. **Ingestion:** validate file signature, size, sheet count and supported formats; identify worksheets and headers.
2. **Profiling:** detect data types, currencies, dates, missing values, duplicates and candidate dimensions/measures.
3. **Mapping:** propose business meanings; require confirmation for ambiguous fields, currencies and date ranges. Never silently infer financial definitions.
4. **Analytics:** calculate totals, averages, growth, ratios and grouped metrics deterministically. Use decimal arithmetic for money; handle zero denominators and missing values explicitly.
5. **Chart recommendations:** time series → line chart; categorical comparisons → bar chart; composition → suitable stacked or pie chart when appropriate.
6. **Composition:** build a versioned report specification with KPIs, charts, tables, text and branding.
7. **Preview:** allow editing, reordering and removing sections.
8. **Export:** render the same report specification in Chromium, wait for charts and fonts, paginate and store PDF privately.
9. **Reuse:** apply saved mappings and layouts to new dataset versions; flag schema changes for confirmation.

AI may summarize verified metrics but must not calculate financial values or receive full customer spreadsheets by default.

## 5. Frontend structure

```text
sheet-report-ui/src/app/
  core/ (auth, guards, interceptors, services)
  shared/ (components, models, charts, utilities)
  features/
    landing/
    dashboard/
    data-upload/
    data-mapping/
    report-builder/
    report-preview/
    report-history/
    templates/
    branding/
    billing/
    settings/
  app.routes.ts
```

Lazy-load feature routes. Use web workers for expensive browser operations, virtualized data previews and bounded chart datasets. Keep the report specification independent of UI components.

## 6. Backend structure

```text
sheet-report-api/src/main/java/com/sheetreport/
  auth/
  user/
  workspace/
  dataset/
  ingestion/
  profiling/
  analytics/
  report/
  template/
  branding/
  export/
  storage/
  job/
  billing/
  ai/
  common/
```

Each module owns its domain, services, repositories, DTOs and controllers where applicable. Separate source adapters from analytics so Google Sheets, databases and APIs can be added later.

## 7. Data model

| Entity | Key fields |
|---|---|
| users | id, email, name |
| workspaces | id, owner_id, name |
| workspace_members | workspace_id, user_id, role |
| datasets | id, workspace_id, name |
| dataset_versions | id, dataset_id, storage_key, schema_json, checksum |
| reports | id, workspace_id, dataset_id, status |
| report_versions | id, report_id, dataset_version_id, content_json, version |
| templates | id, workspace_id, mapping_json, layout_json |
| exports | id, report_version_id, storage_key, status |
| jobs | id, workspace_id, type, status, attempts, lease_until |
| subscriptions | id, workspace_id, provider_reference, status |

Use foreign keys, workspace-scoped authorization and immutable report/dataset versions. Store flexible layouts in JSONB rather than separate tables for each chart type.

Example report specification:

```json
{
  "schemaVersion": 1,
  "title": "Monthly Business Report",
  "theme": "professional",
  "sections": [
    {"type": "kpi", "metric": "revenue", "aggregation": "SUM"},
    {"type": "chart", "chartType": "LINE", "xAxis": "month", "yAxis": "revenue"},
    {"type": "summary", "source": "computed_metrics"}
  ]
}
```

## 8. Example report and correctness

| Month | Revenue (INR) | Expenses (INR) | Difference (INR) |
|---|---:|---:|---:|
| Jan | 80,000 | 50,000 | 30,000 |
| Feb | 95,000 | 55,000 | 40,000 |
| Mar | 120,000 | 65,000 | 55,000 |
| Apr | 150,000 | 75,000 | 75,000 |
| May | 180,000 | 90,000 | 90,000 |
| Jun | 220,000 | 110,000 | 110,000 |
| Total | 845,000 | 445,000 | 400,000 |

Expected KPIs: revenue INR 845,000; revenue less expenses INR 400,000; margin 47.34%; January-to-June revenue growth 175%. Call the difference net profit only if all relevant costs are included. Generate revenue/expense trend and monthly difference charts, plus a factual executive summary.

## 9. Performance, security and reliability

- Stream spreadsheet parsing where possible; enforce file, row, column, decompression and processing limits. Reject unsupported encrypted or macro-enabled files initially; never execute macros or fetch external workbook links.
- Treat formulas carefully: use supported evaluation or clearly identify cached values; flag unsupported formulas and errors.
- Aggregate server-side, paginate previews and cache by dataset version plus report specification hash.
- Bound PDF worker concurrency; isolate browser processes, block untrusted network access and sanitize user-provided content.
- Persist jobs with leases, idempotency, bounded retries, timeouts and observable status.
- Enforce workspace authorization on every resource; use private storage and short-lived signed downloads.
- Encrypt transport and stored sensitive data; avoid logging spreadsheet contents. Provide retention and deletion controls.
- Apply authentication, upload rate limits and tenant isolation before accepting real customer data.
- Verify payment webhooks and enforce usage limits server-side.
- Test numerical correctness, malformed inputs, cross-tenant access, export pagination and large-file behavior.

## 10. MVP roadmap

| Phase | Target | Deliverables |
|---|---|---|
| Foundation | Days 1–3 | Angular, Spring Boot, migrations, Docker, basic UI |
| Data engine | Days 4–7 | Excel/CSV ingestion, profiling, mapping, deterministic metrics |
| Reports | Days 8–14 | Chart recommendations, KPIs, editable report, three templates |
| Export | Days 15–20 | PDF export, branding, reusable configurations |
| Commercial beta | Days 21–30 | Authentication, isolation, billing, landing page, security/performance tests, onboarding |

The 30-day target is ambitious for part-time work. Build the engine first with synthetic or non-sensitive data. Do not launch publicly before security controls are ready.

### MVP acceptance criteria

- [ ] Ten varied representative spreadsheets produce verified metrics or explicit validation errors.
- [ ] Users can confirm mappings and correct chart recommendations.
- [ ] PDF export matches the preview without clipping or missing charts.
- [ ] Reusing a template with a new dataset preserves mappings or flags incompatibilities.
- [ ] Failed jobs terminate safely and expose actionable errors.
- [ ] Automated tests verify tenant isolation and numerical accuracy.
- [ ] Beta users can complete upload-to-export without developer assistance.

## 11. Monetization hypotheses

| Feature | Free | Pro ($9/mo) | Business ($29/mo) |
|---|---|---|---|
| Reports/month | 3 | 50 | 250 |
| Templates | Basic | Advanced | Advanced |
| Branding | Watermark | Custom | Custom |
| Reusable templates | Limited | Yes | Yes |
| AI summaries | No | Optional | Optional |
| Team access and scheduling | No | No | Planned |

Proposed prices and limits require customer validation. At 100 customers paying $9/month, gross recurring revenue is $900/month before fees, taxes and costs.

Estimated low-traffic operating budget: INR 500–5,000/month, excluding domain registration, taxes and payment fees. Actual costs depend on usage, storage and PDF/AI processing.

## 12. Scope boundaries and expansion

Avoid microservices, Kubernetes, full spreadsheet editing, native mobile apps, complex AI agents and enterprise integrations in V1.

- V1: Excel/CSV to branded PDF reports.
- V2: reusable templates and recurring reporting workflows.
- V3: Google Sheets and live dashboards.
- V4: scheduled delivery and monitoring alerts.
- V5: public API and white-label reporting.

## 13. Validation and open decisions

Interview prospective customers, test a prototype with representative spreadsheets, and seek five paying beta customers before expanding. Measure time saved, repeat usage, export success and conversion to paid plans.

Open decisions: initial customer niche, supported spreadsheet structures, exact upload limits, retention policy, payment provider, hosting provider and AI provider. The main risks are messy input data, incorrect semantic interpretation, PDF rendering reliability and customer acquisition. Architecture is a proposal, not an implemented or tested system.
