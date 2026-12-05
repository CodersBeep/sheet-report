import { ColumnMapping } from './models/mapping.models';
import { DataType } from './models/dataset.models';
import { isDateColumn, isMoney, isMoneyName, unitsCompatible } from './units';

const col = (columnName: string, businessMeaning: string, dataType: DataType = DataType.NUMBER): ColumnMapping =>
  ({ columnName, dataType, businessMeaning, missingCount: 0, duplicateCount: 0, isDimension: false, isMeasure: true, userModified: false });

describe('unit rule', () => {
  it('treats money meanings and CURRENCY columns as money', () => {
    expect(isMoney(col('A', 'Revenue / Sales'))).toBe(true);
    expect(isMoney(col('B', 'Cost / Expense'))).toBe(true);
    expect(isMoney(col('C', 'Profit / Margin'))).toBe(true);
    expect(isMoney(col('D', 'Unmapped / Generic', DataType.CURRENCY))).toBe(true);
    expect(isMoney(col('Hours', 'Quantity / Volume'))).toBe(false);
  });

  it('refuses to mix amounts and other numbers, and allows same family', () => {
    const revenue = col('Revenue', 'Revenue / Sales');
    const hours = col('Hours', 'Quantity / Volume');
    expect(unitsCompatible([revenue], hours)).toBe(false);
    expect(unitsCompatible([hours], revenue)).toBe(false);
    expect(unitsCompatible([revenue], col('Cost', 'Cost / Expense'))).toBe(true);
    expect(unitsCompatible([], hours)).toBe(true);
  });

  it('finds date columns by type or meaning', () => {
    expect(isDateColumn(col('d', 'Unmapped / Generic', DataType.DATE))).toBe(true);
    expect(isDateColumn(col('d', 'Transaction Date', DataType.TEXT))).toBe(true);
    expect(isDateColumn(col('d', 'Unmapped / Generic', DataType.TEXT))).toBe(false);
  });
});

describe('isMoneyName', () => {
  it('is money for KPI columns and money-like names', () => {
    for (const n of ['Revenue', 'Cost', 'Amount (USD)', 'Unit Price', 'Sales', '$ Spend', 'Fee INR', 'Total Profit']) expect(isMoneyName(n)).toBe(true);
    expect(isMoneyName('Spend', ['spend'])).toBe(true);
  });
  it('is not money for counts and quantities', () => {
    for (const n of ['Hours', 'Units Sold', 'Qty', 'Quantity', 'Order Count', 'Days', 'Number of Orders', 'Total Hours', 'Branch', '']) expect(isMoneyName(n)).toBe(false);
  });
});
