import { vi } from 'vitest';

/** In-memory Storage. Newer Node versions define a global localStorage that shadows jsdom's and throws, so tests install this. */
export function installFakeStorage(): void {
  const make = (): Storage => {
    const m = new Map<string, string>();
    return {
      get length() { return m.size; },
      clear: () => m.clear(),
      getItem: k => m.get(k) ?? null,
      key: i => [...m.keys()][i] ?? null,
      removeItem: k => void m.delete(k),
      setItem: (k, v) => void m.set(k, String(v))
    };
  };
  vi.stubGlobal('localStorage', make());
  vi.stubGlobal('sessionStorage', make());
}
