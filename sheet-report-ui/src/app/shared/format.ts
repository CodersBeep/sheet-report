const nf = new Intl.NumberFormat('en-US', { maximumFractionDigits: 2 });

/** US-style display of a computed value: $845,000, 47.34%, 1,200. Display only; the server does the math. */
export function formatMetric(value: number | null | undefined, unit: string | undefined): string {
  if (value === null || value === undefined) return 'n/a';
  const u = (unit ?? '').trim();
  if (u === '%') return `${nf.format(value)}%`;
  if (/^[A-Z]{3}$/.test(u)) {
    try {
      return new Intl.NumberFormat('en-US', { style: 'currency', currency: u, minimumFractionDigits: 0, maximumFractionDigits: 2 }).format(value);
    } catch { /* not a real currency code: show as a unit below */ }
  }
  return u ? `${nf.format(value)} ${u}` : nf.format(value);
}
