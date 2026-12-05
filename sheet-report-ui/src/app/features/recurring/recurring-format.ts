/** 1 → "1st", 22 → "22nd". */
export function ordinal(n: number): string {
  const s = n % 100 >= 11 && n % 100 <= 13 ? 'th' : ({ 1: 'st', 2: 'nd', 3: 'rd' } as Record<number, string>)[n % 10] ?? 'th';
  return `${n}${s}`;
}

export const REMINDER_DAYS = Array.from({ length: 28 }, (_, i) => i + 1);
