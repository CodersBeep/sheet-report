import { ColumnProfile, DataType } from '../models/dataset.models';

export interface ColumnMapping {
  columnName: string;
  dataType: DataType;
  missingCount: number;
  duplicateCount: number;
  isDimension: boolean;
  isMeasure: boolean;
  businessMeaning: string;
  userModified: boolean;
}

export const BUSINESS_MEANINGS = [
  'Revenue / Sales',
  'Cost / Expense',
  'Profit / Margin',
  'Quantity / Volume',
  'Customer ID / Name',
  'Product ID / Name',
  'Category / Sub-category',
  'Region / Country / Location',
  'Transaction Date',
  'Order / Invoice ID',
  'Status / Stage',
  'Unmapped / Generic'
] as const;
