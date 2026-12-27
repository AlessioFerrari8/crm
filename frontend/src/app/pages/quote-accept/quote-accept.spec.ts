import { registerLocaleData } from '@angular/common';
import { HttpContext, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import localeIt from '@angular/common/locales/it';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { describe, expect, it } from 'vitest';

import { SKIP_ERROR_TOAST } from '../../core/error-toast.interceptor';
import { QuoteAccept } from './quote-accept';

// in app la registra main.ts
registerLocaleData(localeIt, 'it-IT');

describe('public quote page', () => {
  it('shows no expiry when there is none, and why the server refused', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
    const fixture = TestBed.createComponent(QuoteAccept);
    const http = TestBed.inject(HttpTestingController);
    http.expectOne((r) => r.method === 'GET').flush({ number: 'P-1', customer: 'Rossi', total: '10', validUntil: null, accepted: false });
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    expect(page.querySelector('p')?.textContent).not.toMatch(/null|valid/i);

    (page.querySelector('button.btn-primary') as HTMLButtonElement).click();
    const accept = http.expectOne((r) => r.method === 'POST');
    // il messaggio è già nella pagina: niente avviso doppio
    expect(accept.request.context.get(SKIP_ERROR_TOAST)).toBe(true);
    accept.flush({ message: 'Il preventivo è scaduto' }, { status: 400, statusText: 'x' });
    fixture.detectChanges();
    expect(page.querySelector('.alert-error')?.textContent).toContain('Il preventivo è scaduto');
  });
});
