import { ColumnMapping } from './models/mapping.models';
import { DataType } from './models/dataset.models';

export const MONEY_MEANINGS = ['Revenue / Sales', 'Cost / Expense', 'Profit / Margin'];

/** Money = a money meaning or the CURRENCY data type; everything else is a plain number. */
export function isMoney(column: Pick<ColumnMapping, 'businessMeaning' | 'dataType'>): boolean {
  return MONEY_MEANINGS.includes(column.businessMeaning) || column.dataType === DataType.CURRENCY;
}

/** True when `candidate` can join `selected` without mixing amounts and other numbers. */
export function unitsCompatible(selected: ColumnMapping[], candidate: ColumnMapping): boolean {
  return selected.every(s => isMoney(s) === isMoney(candidate));
}

export function isDateColumn(column: Pick<ColumnMapping, 'businessMeaning' | 'dataType'>): boolean {
  return column.dataType === DataType.DATE || column.businessMeaning === 'Transaction Date';
}

export const UNIT_MESSAGE = 'Amounts and other numbers go in separate charts.';

const COUNT_WORDS = /\b(hours?|hrs?|units|qty|quantity|count|days?|number of)\b/i;
// A bare "Total" or "Value" may be a score or a count; a named total ("Order total", "Subtotal") is money.
const MONEY_WORDS = /[$\u20ac\u00a3\u00a5\u20b9]|\b(USD|EUR|GBP|INR|JPY|CAD|AUD|CHF|CNY)\b|\b(amount|revenue|cost|price|sales|expense|profit|fee)s?\b|\b(order|invoice|grand|line|sub) ?totals?\b|\bsubtotals?\b/i;

/**
 * Is a chart/table series money? Yes when it is a KPI revenue or cost column, or its name says so;
 * never when the name says count or quantity. The PDF renderer (MoneyColumns.java) uses the same rule.
 */
export function isMoneyName(name: string | undefined, kpiColumns: readonly (string | undefined)[] = []): boolean {
  const n = (name ?? '').trim();
  if (!n) return false;
  if (kpiColumns.some(c => !!c && c.trim().toLowerCase() === n.toLowerCase())) return true;
  if (COUNT_WORDS.test(n)) return false;
  return MONEY_WORDS.test(n);
}
