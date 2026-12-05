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
