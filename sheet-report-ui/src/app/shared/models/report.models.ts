export interface ReportSection {
  type: 'kpi' | 'chart' | 'summary';
  title: string;
  dataPoints: string[];
  chartType?: string;
}

export interface ReportSpecification {
  title: string;
  theme: string;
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