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

/** The API proposes internal codes; the mapping screen shows these labels. Ambiguous codes stay unmapped for the user to decide. */
export function meaningLabel(code: string | undefined): (typeof BUSINESS_MEANINGS)[number] {
  switch (code) {
    case 'revenue': return 'Revenue / Sales';
    case 'expenses': return 'Cost / Expense';
    case 'dates': return 'Transaction Date';
    case 'identifier': return 'Order / Invoice ID';
    case 'dimension': return 'Category / Sub-category';
    case 'location': return 'Region / Country / Location';
    default: return 'Unmapped / Generic'; // currency_amount, measure, general, or an unknown code
  }
}
