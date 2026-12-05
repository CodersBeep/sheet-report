# Phase 1 report contract

The single definition of the report specification for Phase 1 (grouping, periods, comparisons, tables, notes). Backend (`ReportSpecification.java`, `MetricResult.java`) and frontend (`report.models.ts`) already contain these fields. Build against this document; do not invent other fields.

Principle: **every number is computed by the server from the user's rows**, deterministically, with `BigDecimal`. The client only configures and displays. Anything skipped (blank cells, unparseable dates) becomes a section `warning`, never a silent zero.

## Report level

| Field | Set by | Meaning |
|---|---|---|
| `periodColumn` | user | Name of a date column. Optional. Defines the reporting period and time buckets. |
| `granularity` | user | `MONTH` (default), `QUARTER`, `YEAR`. Bucket size for anything grouped by the period column and for KPI comparison. |
| `periodStart`, `periodEnd` | server | Earliest and latest parseable date in `periodColumn`, ISO `yyyy-MM-dd`. Absent when no `periodColumn` or no parseable dates. |
| `currency` | user | ISO code (e.g. `USD`) used as the unit for money metrics, as today. |

### Dates
Accept ISO `yyyy-MM-dd`, ISO date-time, `yyyy/MM/dd`, `M/d/yyyy` and `M/d/yy` (US order). A column is treated as day-first (`d/M/yyyy`) only if some value's first component is > 12; if that is the case for some values and not determinable for others, use day-first and add a warning that the order was inferred. Excel dates already arrive as ISO strings. Unparseable or blank dates: row is excluded from period-based results and counted in a warning ("N row(s) have no readable date in "X" and were left out of period figures.").

### Buckets and labels
- MONTH: label `Jan 2026` (English, `MMM yyyy`). QUARTER: `Q1 2026`. YEAR: `2026`.
- Buckets are chronological and **gap-filled** from the first to the last bucket: missing buckets are `0` for SUM/COUNT and `null` for AVG/MIN/MAX.

## Section types

### `kpi`
Existing behaviour stays (revenueColumn/costColumn, or `dataPoints` + `aggregation`), with two changes:

1. **Row-order growth is removed.** The old "Growth" (first row vs last row) is misleading on transaction data and must no longer be produced.
2. **Period growth.** When the report has a `periodColumn` and `revenueColumn` is set, add `Growth (first to last <month|quarter|year>)` = (last bucket revenue − first bucket revenue) / first bucket revenue × 100, 2 dp, unit `%`. Omit with a warning when the first bucket is zero or there is only one bucket. (With the architecture example rows dated Jan–Jun 2026 this is 175.00%.)

`compare: true` (needs `periodColumn`): every metric is computed **for the latest bucket only**, and each `MetricResult` also gets `previousValue` (same metric for the bucket before), `change` and `changeUnit`:
- amounts: `change` = (value − previous) / |previous| × 100, 2 dp, `changeUnit` `%`; null when previous is 0 or missing.
- metrics whose unit is `%` (margin): `change` = value − previous in percentage points, `changeUnit` `pts`.
- Set section `currentPeriodLabel` / `previousPeriodLabel` (bucket labels, or date ranges when the latest bucket is incomplete, see below). Growth (first to last) is not shown in compare mode.
- **Like-for-like when the latest bucket is incomplete.** Let `lastDate` be the latest readable date in the period column and `curStart` the start of the latest bucket. If `lastDate` is before the last day of that bucket, the previous-period figures (all metrics, including margin and its change in pts) use only rows of the previous bucket dated on or before the same point in the period: `prevStart` plus the same number of whole months and the same day of month as `lastDate` is into the current bucket (e.g. Jul 1 – Aug 19 compares with Apr 1 – May 19; Aug 1 – Aug 19 with Jul 1 – Jul 19), with the day clamped to the end of that month and the cutoff clamped to the previous bucket's last day. Current figures still use all rows of the latest bucket. Labels become ranges: `currentPeriodLabel` `Jul 1 – Aug 19, 2026`, `previousPeriodLabel` `Apr 1 – May 19, 2026` (`MMM d`, year once at the end when both ends share a year, otherwise on both ends; within one month the month is written once: `Aug 1–19, 2026`). The summary sentence uses the same labels. When the latest bucket is complete, labels (`Q3 2026`, `Jul 2026`) and behaviour are unchanged.
- If there is no previous bucket: metrics for the latest bucket, comparison fields null, warning "Only one <month> of data, so there is nothing to compare with."
- `compare` without `periodColumn`: ignore it and add a warning.

### `chart` and `table` (grouped)
Configuration: `groupBy` (a column name), `measures` (one or more value columns), `aggregation` (default SUM; COUNT counts rows per group and ignores measures' values), `topN` (optional, categories only; a chart with no `topN`, or `topN` <= 0, defaults to 12, tables never default), `chartType` (`line` | `bar`, chart only).

- If `groupBy` equals the report's `periodColumn`: group into time buckets (chronological, gap-filled, as above). `topN` ignored.
- Otherwise group by the column's text value (trimmed; blank → `(blank)`). Order groups by the first measure, descending (ties by label). If `topN` is set and there are more groups, keep the top N and fold the rest into one `Other` group (aggregated with the same aggregation over the folded rows, not by adding up group results, so AVG stays correct).
- **Default cap for charts.** A `chart` (not a `table`) grouped by a category column with `topN` null or <= 0 uses `topN` = 12, folding the rest into `Other` the same way. When this default folds groups, the section gets a warning: `Showing the 12 largest of 314 SKU values; the other 302 are combined in "Other".` (real column name and counts). No warning when there are 12 groups or fewer, or when `topN` was set explicitly.
- Output (computed): `labels` = group labels; `series` = one entry per measure (`name` = measure column, `values` aligned with labels). For COUNT, one series named `Count`.
- `table` additionally gets `totals`: one per series, over all included rows, for SUM and COUNT; null for AVG/MIN/MAX.
- Non-numeric/blank measure cells are skipped with the existing warnings.
- **Backward compatibility:** a chart with no `groupBy` keeps today's behaviour (`dataPoints[0]` as x, the rest as series, one point per row).

### `summary`
`text` = plain-English sentences, built only from computed values (no other numbers), using `MetricFormat` for money/percent:
1. Period sentence when known: "This report covers Jan 4, 2026 to Aug 20, 2026."
2. From the first KPI section with revenue: "Revenue was $173,725 and expenses were $61,420, leaving $112,305 (a 64.65% margin)." (adapt when there is no cost column).
3. If a KPI section used `compare`: "Revenue for Aug 2026 was $X, up 12.3% from $Y in Jul 2026." For an incomplete period the labels are day ranges and take "for": "Revenue for Aug 1–28, 2026 was $X, up 5% from $Y for Jul 1–28, 2026." (down / "the same as" / no comparison wording as appropriate).
4. From the first grouped chart/table on a category column with SUM: "<Top label> was the largest <groupBy column, lower-case>, at $Y (Z% of the total)."
Separate sentences with a space; paragraphs with `\n\n`. Empty string when nothing is available.

### `notes`
The user's own commentary. `text` is input, **never computed or changed** by the server except: trim, and reject (HTTP 400, message "Notes are limited to 5,000 characters.") when longer than 5,000 characters. Rendered as plain text with line breaks; must be HTML-escaped in the PDF.

## Units (front end)
A grouped chart must not put money and non-money measures together (e.g. Hours and Amount). The builder enforces this using column meanings: money = meanings `Revenue / Sales`, `Cost / Expense`, `Profit / Margin`, or data type `CURRENCY`; everything else is non-money.
