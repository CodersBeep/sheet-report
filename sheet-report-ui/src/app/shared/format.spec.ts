import { formatMetric } from './format';

describe('formatMetric', () => {
  it('formats money, percentages and plain numbers the US way', () => {
    expect(formatMetric(845000, 'USD')).toBe('$845,000');
    expect(formatMetric(1234.5, 'USD')).toBe('$1,234.5');
    expect(formatMetric(-500, 'USD')).toBe('-$500');
    expect(formatMetric(47.34, '%')).toBe('47.34%');
    expect(formatMetric(1200, '')).toBe('1,200');
    expect(formatMetric(12, 'units')).toBe('12 units');
  });
  it('handles missing values and unknown currency codes without throwing', () => {
    expect(formatMetric(null, 'USD')).toBe('n/a');
    expect(formatMetric(undefined, '')).toBe('n/a');
    expect(formatMetric(1000, 'ZZZ')).toContain('1,000');
  });
});
