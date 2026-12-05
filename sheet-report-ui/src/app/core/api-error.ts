import { HttpErrorResponse } from '@angular/common/http';

/** The server's own explanation ({"error": "..."}) when it gave one, otherwise the fallback. */
export function apiError(e: unknown, fallback: string): string {
  if (e instanceof HttpErrorResponse) {
    const body = e.error as { error?: unknown; message?: unknown } | string | null;
    const text = typeof body === 'object' && body ? (body.error ?? body.message) : null;
    if (typeof text === 'string' && text.trim()) return text;
    if (e.status === 0) return 'Could not reach the server. Check your connection and try again.';
  }
  return fallback;
}
