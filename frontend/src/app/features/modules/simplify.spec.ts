import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';

import { API_BASE_URL } from '../../core/api-config';
import { AuthService } from '../../services/auth.service';
import { SetupService } from '../setup/setup.service';
import { Simplify } from './simplify';

const module = (key: string, records: number) => ({ key, name: key, description: '', requires: [], enabled: true, records });

describe('simplify the menu', () => {
  it('asks two questions, shows what changes and sends it once', async () => {
    Element.prototype.scrollIntoView ??= () => undefined;
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), { provide: AuthService, useValue: { load: () => of(null) } }]
    });
    const http = TestBed.inject(HttpTestingController);
    const page = TestBed.createComponent(Simplify);
    const done = vi.fn();
    page.componentInstance.done.subscribe(done);
    const root = page.nativeElement as HTMLElement;
    const next = async () => {
      root.querySelector('form')!.dispatchEvent(new Event('submit'));
      await page.whenStable();
    };
    const answer = async (path: string, body: object) => {
      const request = http.expectOne(`${API_BASE_URL}${path}`);
      request.flush(body);
      await page.whenStable();
      return request.request.body;
    };

    await page.whenStable();
    await answer('/api/setup', { trade: null, trades: [{ key: 'installers', name: 'Impianti' }] });
    await next();
    expect(root.querySelector('[role=alert]')!.textContent).not.toBe('');
    root.querySelector('input[value=installers]')!.dispatchEvent(new Event('change'));
    await next();
    await next();
    await answer('/api/setup/proposal', {
      modules: [module('quotes', 42), module('marketing', 0)], on: ['quotes'], withoutInvoices: false,
      names: [{ type: 'asset', before: { one: 'Asset', many: 'Asset' }, after: { one: 'Impianto', many: 'Impianti' } }]
    });
    expect(root.textContent).toContain('42');
    expect(root.textContent).toContain('Impianti');
    await next();
    const sent = await answer('/api/setup/simplify', { undoToken: 't', undoExpiresAt: new Date(Date.now() + 60_000).toISOString() });
    expect(sent).toEqual({ trade: 'installers', modules: ['quotes'], names: true });
    await answer('/api/objects', []);
    expect(done).toHaveBeenCalledOnce();
    expect(TestBed.inject(SetupService).undoable()?.undoToken).toBe('t');
  });
});
