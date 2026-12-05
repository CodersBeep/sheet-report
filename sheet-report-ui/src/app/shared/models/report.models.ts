export type Aggregation = 'SUM' | 'AVG' | 'MIN' | 'MAX' | 'COUNT';
export type Granularity = 'MONTH' | 'QUARTER' | 'YEAR';

export interface Metric {
  name: string;
  value: number | null;
  unit: string;
  previousValue?: number | null;
  change?: number | null;
  changeUnit?: '%' | 'pts';
}

/** See docs/phase1-report-contract.md for what each field means. */
export interface ReportSection {
  type: 'kpi' | 'chart' | 'table' | 'summary' | 'notes';
  title: string;
  dataPoints: string[];
  chartType?: string;
  revenueColumn?: string;
  costColumn?: string;
  aggregation?: Aggregation;
  compare?: boolean;
  groupBy?: string;
  measures?: string[];
  topN?: number;
  warnings?: string[];
  // computed by the server
  metrics?: Metric[];
  labels?: string[];
  series?: { name: string; values: (number | null)[] }[];
  totals?: (number | null)[];
  currentPeriodLabel?: string;
  previousPeriodLabel?: string;
  /** summary: computed sentences; notes: the user's own text */
  text?: string;
}

export interface ReportSpecification {
  title: string;
  theme: string;
  currency?: string;
  branding?: BrandingConfig;
  sections: ReportSection[];
  periodColumn?: string;
  granularity?: Granularity;
  /** computed: ISO dates */
  periodStart?: string;
  periodEnd?: string;
}

export interface BrandingConfig {
  workspaceId: string;
  logoUrl: string;
  primaryColor: string;
  secondaryColor: string;
  fontFamily: string;
  themeName: string;
}

export interface TemplateDefinition {
  id: string;
  name: string;
  description?: string;
  spec: ReportSpecification;
  branding?: BrandingConfig;
}