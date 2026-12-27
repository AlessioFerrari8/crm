import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router, UrlTree } from '@angular/router';
import { isObservable, lastValueFrom, of } from 'rxjs';

import { API_BASE_URL } from '../../core/api-config';
import { IMeResponse } from '../../models/IMeResponse';
import { AuthService } from '../../services/auth.service';
import { I18nService } from '../../services/i18n';
import { Onboarding } from './onboarding';
import { onboardingGuard } from './onboarding.guard';
import { readDraft, writeDraft } from './setup-draft';

const status = {
  done: false, trade: null, company: { name: 'Anna Verdi', vatNumber: null, city: null, fiscalRegime: 'RF01' },
  trades: [{ key: 'workshop', name: 'Officina' }], sampleData: false, invoiceNumbering: { lastUsed: null, next: 1, example: 'FT2026-0001' }
};
const module = (key: string) => ({ key, name: key, description: '', requires: [], enabled: true, records: 0 });
const proposal = { modules: [module('quotes'), module('invoices')], on: ['quotes', 'invoices'], names: [], withoutInvoices: false };

describe('guided start', () => {
  const user = signal<Partial<IMeResponse> | null>(null);
  const owner = { name: 'Anna Verdi', email: 'anna@example.com', roles: ['owner'], installation: { fresh: true, setupDone: false, trade: null } };
  const auth = {
    user,
    status: () => of({ onboarded: false, setupTokenRequired: true }),
    onboarding: vi.fn(() => (user.set(owner), of(owner))),
    load: () => of(null)
  };
  let http: HttpTestingController;
  let page: ComponentFixture<Onboarding>;

  const el = <T extends HTMLElement>(css: string) => page.nativeElement.querySelector(css) as T;
  const type = (css: string, value: string) => {
    el<HTMLInputElement>(css).value = value;
    el(css).dispatchEvent(new Event('input'));
  };
  const pick = async (name: string, value: string) => {
    el(`input[name=${name}][value=${value}]`).dispatchEvent(new Event('change'));
    await page.whenStable();
  };
  const next = async () => {
    el('form').dispatchEvent(new Event('submit'));
    await page.whenStable();
  };
  const answer = async (method: string, path: string, body: unknown) => {
    const request = http.expectOne((r) => r.method === method && r.url === `${API_BASE_URL}${path}`);
    request.flush(body as object);
    await page.whenStable();
    return request.request.body;
  };
  const open = async () => {
    page = TestBed.createComponent(Onboarding);
    await page.whenStable();
  };

  beforeEach(() => {
    localStorage.clear();
    window.matchMedia ??= (() => ({ matches: false })) as never;
    user.set(null);
    auth.onboarding.mockClear();
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([{ path: '**', children: [] }]), { provide: AuthService, useValue: auth }]
    });
    TestBed.inject(I18nService).use('it');
    http = TestBed.inject(HttpTestingController);
  });

  it('asks five questions and sends the answers', async () => {
    await open();
    await next();
    expect(auth.onboarding).not.toHaveBeenCalled();
    expect(el('#setup-name-error').textContent).not.toBe('');

    type('#setup-name', 'Anna Verdi');
    type('#setup-email', 'anna@example.com');
    type('#setup-password', 'Prova123!');
    type('#setup-token', 'abc');
    await next();
    expect(auth.onboarding).toHaveBeenCalledWith({ workspaceName: 'Anna Verdi', name: 'Anna Verdi', email: 'anna@example.com', password: 'Prova123!', setupToken: 'abc' });
    expect(JSON.stringify(localStorage)).not.toMatch(/Prova123|abc/);

    await answer('GET', '/api/setup', status);
    expect(el<HTMLInputElement>('#setup-company').value).toBe('');
    type('#setup-company', 'Verdi srl');
    await next();
    expect(await answer('POST', '/api/setup', status)).toEqual({ company: { name: 'Verdi srl', vatNumber: '', city: '', fiscalRegime: 'RF01' } });

    await pick('trade', 'workshop');
    await next();
    await answer('POST', '/api/setup/proposal', { ...proposal, on: ['quotes'] });
    await pick('invoicing', 'yes');
    expect(await answer('POST', '/api/setup/proposal', proposal)).toEqual({ trade: 'workshop', invoicing: 'yes' });
    type('#setup-last', '41');
    await page.whenStable();
    expect(el('#setup-last-help').textContent).toContain('FT2026-0042');
    await next();

    expect(el('input[value=sample]')).toBeNull();
    await pick('start', 'customers');
    await next();
    expect(await answer('POST', '/api/setup', status)).toEqual({ trade: 'workshop', invoicing: 'yes', modules: ['quotes', 'invoices'], lastInvoice: 41 });
    await answer('GET', '/api/objects', []);
    expect(TestBed.inject(Router).url).toBe('/o/company?import=1');
    expect(localStorage.getItem('setup-draft')).toBeNull();
  });

  it('never leaves out the last invoice, however slow the list of modules is', async () => {
    user.set(owner);
    writeDraft({ ...readDraft(), email: 'anna@example.com', step: 4, trade: 'workshop' });
    await open();
    await answer('GET', '/api/setup', status);
    await answer('POST', '/api/setup/proposal', { ...proposal, on: ['quotes'] });
    await pick('invoicing', 'yes');
    await next();
    expect(el('input[name=invoicing]')).not.toBeNull();

    http.expectOne(`${API_BASE_URL}/api/setup/proposal`).flush(null, { status: 502, statusText: 'Bad Gateway' });
    await page.whenStable();
    type('#setup-last', '41');
    await next();
    await pick('start', 'empty');
    await next();
    await answer('POST', '/api/setup/proposal', proposal);
    expect(await answer('POST', '/api/setup', status)).toEqual({ trade: 'workshop', invoicing: 'yes', modules: ['quotes', 'invoices'], lastInvoice: 41 });
  });

  it('goes on from where the owner stopped, and forgets the answers of somebody else', async () => {
    user.set(owner);
    writeDraft({ ...readDraft(), email: 'anna@example.com', step: 3, trade: 'workshop' });
    await open();
    await answer('GET', '/api/setup', status);
    expect(el<HTMLInputElement>('input[value=workshop]').checked).toBe(true);
    page.destroy();

    writeDraft({ ...readDraft(), email: 'luca@example.com', step: 3 });
    await open();
    await answer('GET', '/api/setup', status);
    expect(el('#setup-company')).not.toBeNull();
  });

  it('opens only for who has to do it', async () => {
    const go = async () => {
      const result = TestBed.runInInjectionContext(() => onboardingGuard({} as never, {} as never));
      const value = isObservable(result) ? await lastValueFrom(result) : result;
      return value instanceof UrlTree ? value.toString() : value;
    };
    expect(await go()).toBe(true);
    user.set(owner);
    expect(await go()).toBe(true);
    user.set({ ...owner, roles: ['admin'] });
    expect(await go()).toBe('/');
    user.set({ ...owner, installation: { fresh: true, setupDone: true, trade: 'shop' } });
    expect(await go()).toBe('/');
    user.set({ ...owner, installation: { fresh: false, setupDone: false, trade: null } });
    expect(await go()).toBe('/');
  });
});
