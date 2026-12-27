import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, switchMap, throwError } from 'rxjs';

import { AuthService } from '../services/auth.service';
import { currentLang } from '../services/i18n';
import { API_BASE_URL } from './api-config';

const MUTATING_METHODS = new Set(['POST', 'PUT', 'PATCH', 'DELETE']);

// questi non devono mai innescare un refresh: non hanno ancora una sessione, o la stanno chiudendo (un 401 su /refresh
// girerebbe in tondo). Gli altri di /api/auth, /me compreso, si rinnovano come tutto il resto
// portale e pagine pubbliche non hanno la sessione interna: un loro 401 non è un access token scaduto
const NO_RETRY_PATHS = [
  ...['login', 'refresh', 'logout', 'register', 'onboarding', 'status', 'verify-email', 'resend-verification', 'mfa/verify'].map(
    (path) => `/api/auth/${path}`
  ),
  '/api/portal',
  '/api/public'
];

function readCookie(name: string): string | null {
  const match = document.cookie.match(new RegExp('(?:^|; )' + name + '=([^;]*)'));
  return match ? decodeURIComponent(match[1]) : null;
}

// Angular HttpClient allega l'header X-XSRF-TOKEN in automatico SOLO per richieste
// same-origin; qui frontend (:4200) e backend (:8080) sono origin diverse, quindi il cookie
// XSRF-TOKEN (non httpOnly, leggibile da JS apposta - vedi SecurityConfig lato backend) va
// letto e allegato a mano.
export const authInterceptor: HttpInterceptorFn = (req, next) => {
  if (!req.url.startsWith(API_BASE_URL)) {
    return next(req);
  }

  // il server risponde (errori, etichette) nella lingua scelta qui
  let authReq = req.clone({ withCredentials: true, setHeaders: { 'Accept-Language': currentLang() } });

  if (MUTATING_METHODS.has(req.method)) {
    const xsrfToken = readCookie('XSRF-TOKEN');
    if (xsrfToken) {
      authReq = authReq.clone({ setHeaders: { 'X-XSRF-TOKEN': xsrfToken } });
    }
  }

  const authService = inject(AuthService);
  const isAuthPath = NO_RETRY_PATHS.some((path) => req.url.includes(path));

  return next(authReq).pipe(
    catchError((error: unknown) => {
      // 401: l'accesso è scaduto, si rinnova e si riprova. 403 vuol dire che manca il permesso: la sessione è buona
      if (error instanceof HttpErrorResponse && error.status === 401 && !isAuthPath) {
        return authService.refresh().pipe(
          catchError((refreshError: unknown) => {
            // solo un rinnovo rifiutato chiude la sessione: non un limite di richieste, la rete che cade o il server che si riavvia
            if (refreshError instanceof HttpErrorResponse && refreshError.status === 401) authService.clearSession();
            return throwError(() => refreshError);
          }),
          switchMap(() => next(authReq))
        );
      }
      return throwError(() => error);
    })
  );
};
