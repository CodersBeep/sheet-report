export interface ReportSection {
  type: 'kpi' | 'chart' | 'summary';
  title: string;
  dataPoints: string[];
  chartType?: string;
  revenueColumn?: string;
  costColumn?: string;
  aggregation?: 'SUM' | 'AVG' | 'MIN' | 'MAX' | 'COUNT';
  warnings?: string[];
  metrics?: { name: string; value: number; unit: string }[];
  labels?: string[];
  series?: { name: string; values: (number | null)[] }[];
  text?: string;
}

export interface ReportSpecification {
  title: string;
  theme: string;
  currency?: string;
  branding?: BrandingConfig;
  sections: ReportSection[];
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