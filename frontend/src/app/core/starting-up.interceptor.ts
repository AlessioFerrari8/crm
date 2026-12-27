import { HttpErrorResponse, HttpInterceptorFn, HttpResponse } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { retry, tap, throwError, timer } from 'rxjs';

import { I18nService } from '../services/i18n';
import { API_BASE_URL } from './api-config';

// dopo un aggiornamento il server risponde 503 finché non è pronto: circa un minuto di tentativi per le letture
const TRIES = 12;

export function isStartingUp(error: unknown): error is HttpErrorResponse {
  return error instanceof HttpErrorResponse && error.status === 503 && error.error?.code === 'STARTING_UP';
}

// una riga sola, fuori dall'albero di Angular: al primo /me l'app non è ancora disegnata
@Injectable({ providedIn: 'root' })
export class StartingUpLine {
  private readonly i18n = inject(I18nService);
  private element: HTMLElement | null = null;
  private timeout: ReturnType<typeof setTimeout> | undefined;

  show(wait: number): void {
    if (!this.element) {
      this.element = document.createElement('p');
      this.element.setAttribute('role', 'status');
      this.element.className =
        'fixed top-0 inset-x-0 z-60 py-1 px-3 text-center text-sm bg-base-200 text-base-content border-b border-base-300';
      document.body.appendChild(this.element);
    }
    this.element.textContent = this.i18n.t('app.startingUp');
    // se nessuno richiede più niente, la riga se ne va da sola
    clearTimeout(this.timeout);
    this.timeout = setTimeout(() => this.hide(), wait + 3000);
  }

  hide(): void {
    clearTimeout(this.timeout);
    this.element?.remove();
    this.element = null;
  }
}

export const startingUpInterceptor: HttpInterceptorFn = (req, next) => {
  if (!req.url.startsWith(API_BASE_URL)) return next(req);

  const line = inject(StartingUpLine);
  const reading = req.method === 'GET';
  const waitOf = (error: HttpErrorResponse) => (Number(error.headers.get('Retry-After')) || 5) * 1000;

  return next(req).pipe(
    tap({
      next: (event) => event instanceof HttpResponse && line.hide(),
      error: (error: unknown) => isStartingUp(error) && line.show(waitOf(error))
    }),
    // le scritture non si ripetono da sole
    retry({
      delay: (error: unknown, attempt) =>
        reading && isStartingUp(error) && attempt <= TRIES ? timer(waitOf(error)) : throwError(() => error)
    })
  );
};
