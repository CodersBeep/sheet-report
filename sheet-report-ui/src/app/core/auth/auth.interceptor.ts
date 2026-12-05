import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, throwError } from 'rxjs';
import { API_URL } from '../api';
import { AuthService } from './auth.service';

/** Adds the bearer token to API calls, and signs the user out if the server says the token is no longer valid. */
export const authInterceptor: HttpInterceptorFn = (req, next) => {
  const auth = inject(AuthService);
  if (!req.url.startsWith(API_URL)) return next(req);
  const token = auth.token;
  const authed = token ? req.clone({ setHeaders: { Authorization: `Bearer ${token}` } }) : req;
  return next(authed).pipe(
    catchError((err: unknown) => {
      const isAuthCall = req.url.startsWith(`${API_URL}/auth/`);
      if (err instanceof HttpErrorResponse && err.status === 401 && !isAuthCall && auth.signedIn()) auth.logout();
      return throwError(() => err);
    })
  );
};
