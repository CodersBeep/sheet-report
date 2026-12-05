export interface DataTable {
  headers: string[];
  rows: Record<string, any>[];
}

export enum DataType {
  CURRENCY = 'CURRENCY',
  DATE = 'DATE',
  NUMBER = 'NUMBER',
  TEXT = 'TEXT'
}

export interface ColumnProfile {
  columnName: string;
  dataType: DataType;
  missingCount: number;
  duplicateCount: number;
  isDimension: boolean;
  isMeasure: boolean;
  suggestedBusinessMeaning: string;
}

export interface FileUploadResponse {
  workspaceId: string;
  fileName: string;
  fileSize: number;
  headers: string[];
  rows: Record<string, any>[];
  totalRows: number;
  totalColumns: number;
  warnings?: string[];
}

export interface MappingDataset {
  fileName: string;
  totalRows: number;
  totalColumns: number;
  headers: string[];
  rows: Record<string, any>[];
  profiles: ColumnProfile[];
  warnings?: string[];
}
