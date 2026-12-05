const nf = new Intl.NumberFormat('en-US', { maximumFractionDigits: 2 });

/** US-style display of a computed value: $845,000, 47.34%, 1,200. Display only; the server does the math. */
export function formatMetric(value: number | null | undefined, unit: string | undefined): string {
  if (value === null || value === undefined) return 'n/a';
  const u = (unit ?? '').trim();
  if (u === '%') return `${nf.format(value)}%`;
  if (/^[A-Z]{3}$/.test(u)) {
    const whole = Math.round(value * 100) % 100 === 0; // money: no decimals, or exactly two
    try {
      return new Intl.NumberFormat('en-US', { style: 'currency', currency: u, minimumFractionDigits: whole ? 0 : 2, maximumFractionDigits: whole ? 0 : 2 }).format(value);
    } catch { /* not a real currency code: show as a unit below */ }
  }
  return u ? `${nf.format(value)} ${u}` : nf.format(value);
}

const MONTHS = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];

/** "2026-01-04" -> "Jan 4, 2026". Parsed by hand so the local time zone can never shift the day. Unreadable input is returned as is. */
export function formatIsoDate(iso: string | null | undefined): string {
  const m = /^(\d{4})-(\d{2})-(\d{2})/.exec((iso ?? '').trim());
  if (!m) return iso ?? '';
  const month = Number(m[2]);
  const day = Number(m[3]);
  if (month < 1 || month > 12 || day < 1 || day > 31) return iso ?? '';
  return `${MONTHS[month - 1]} ${day}, ${m[1]}`;
}

/** "Jan 4, 2026 – Aug 20, 2026", or '' when there is no start or end. */
export function formatPeriod(start: string | null | undefined, end: string | null | undefined): string {
  if (!start || !end) return '';
  return `${formatIsoDate(start)} – ${formatIsoDate(end)}`;
}

/** The small comparison line under a KPI value. Neutral wording: up or down is not good or bad by itself. */
export function formatComparison(
  m: { value: number | null; unit: string; previousValue?: number | null; change?: number | null; changeUnit?: string },
  previousLabel?: string
): string {
  const vs = previousLabel ? ` vs ${previousLabel}` : '';
  if (m.change !== null && m.change !== undefined) {
    if (m.change === 0) return `No change${vs}`;
    const arrow = m.change > 0 ? '▲' : '▼';
    const amount = nf.format(Math.abs(m.change));
    return `${arrow} ${amount}${m.changeUnit === 'pts' ? ' pts' : '%'}${vs}`;
  }
  if (m.previousValue !== null && m.previousValue !== undefined) return `Previous: ${formatMetric(m.previousValue, m.unit)}`;
  return '';
}
