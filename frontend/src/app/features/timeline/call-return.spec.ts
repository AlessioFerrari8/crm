import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { vi } from 'vitest';

import { AuthService } from '../../services/auth.service';
import { I18nService } from '../../services/i18n';
import { CallReturnBar, CallReturnService } from './call-return';

interface FakeUser {
  disabledModules?: string[];
  permissions?: Record<string, { read: boolean; write: boolean; execute: boolean; scope: string }>;
}

const canWrite = { activity: { read: true, write: true, execute: false, scope: 'ALL' } };

describe('call-return', () => {
  const user = signal<FakeUser | null>(null);
  let http: HttpTestingController;
  let service: CallReturnService;

  const visibility = (state: 'visible' | 'hidden') => {
    Object.defineProperty(document, 'visibilityState', { configurable: true, value: state });
    document.dispatchEvent(new Event('visibilitychange'));
  };
  const leaveAndReturn = () => {
    visibility('hidden');
    visibility('visible');
  };
  const text = (f: ComponentFixture<unknown>) => (f.nativeElement as HTMLElement).textContent!.replace(/\s+/g, ' ').trim();
  const button = (f: ComponentFixture<unknown>, label: string) =>
    [...(f.nativeElement as HTMLElement).querySelectorAll('button')].find((b) => b.textContent!.includes(label)) as HTMLButtonElement;

  const render = async (): Promise<ComponentFixture<CallReturnBar>> => {
    const fixture = TestBed.createComponent(CallReturnBar);
    fixture.autoDetectChanges();
    await fixture.whenStable();
    return fixture;
  };

  // un ricaricamento della pagina: nuovo iniettore, nuovo servizio, stesso sessionStorage
  const reload = () => {
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), { provide: AuthService, useValue: { user } }]
    });
    http = TestBed.inject(HttpTestingController);
    TestBed.inject(I18nService).use('it');
    service = TestBed.inject(CallReturnService);
  };

  beforeEach(() => {
    visibility('visible');
    sessionStorage.clear();
    user.set({ permissions: canWrite, disabledModules: [] });
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), { provide: AuthService, useValue: { user } }]
    });
    http = TestBed.inject(HttpTestingController);
    TestBed.inject(I18nService).use('it');
    service = TestBed.inject(CallReturnService);
  });

  afterEach(() => {
    http.verify();
    visibility('visible');
  });

  it('asks how it went only after leaving and coming back', async () => {
    const f = await render();
    service.arm('r1', 'Mario', 'phone');
    await f.whenStable();
    expect(text(f)).toBe('');
    leaveAndReturn();
    await f.whenStable();
    expect(text(f)).toContain("Com'è andata con Mario?");
    expect(text(f)).toContain('Risposto');
    expect(text(f)).toContain('Non risponde');
    expect(text(f)).toContain('Richiamare');
    expect(text(f)).toContain('Ignora');
  });

  it('saves an outgoing call with outcome and note, then closes', async () => {
    const f = await render();
    service.arm('r1', 'Mario', 'phone');
    leaveAndReturn();
    await f.whenStable();

    const input = f.nativeElement.querySelector('input') as HTMLInputElement;
    input.value = 'Richiama lunedì';
    input.dispatchEvent(new Event('input'));
    await f.whenStable();
    button(f, 'Risposto').click();
    await f.whenStable();

    const req = http.expectOne((r) => r.url.endsWith('/api/activities') && r.method === 'POST');
    const body = req.request.body;
    expect(body).toMatchObject({
      kind: 'call',
      channel: 'phone',
      direction: 'out',
      outcome: 'answered',
      recordIds: ['r1'],
      body: 'Richiama lunedì'
    });
    expect(body.durationMin).toBeUndefined();
    expect(Number.isNaN(Date.parse(body.occurredAt))).toBe(false);
    req.flush({ id: 'a1' });
    await f.whenStable();
    expect(service.visible()).toBeNull();
    expect(text(f)).not.toContain("Com'è andata");
  });

  it('saves WhatsApp as a chat on the whatsapp channel', async () => {
    const f = await render();
    service.arm('r1', null, 'whatsapp');
    leaveAndReturn();
    await f.whenStable();
    expect(text(f)).toContain("Com'è andata?");
    button(f, 'Non risponde').click();
    const req = http.expectOne((r) => r.url.endsWith('/api/activities') && r.method === 'POST');
    expect(req.request.body).toMatchObject({ kind: 'chat', channel: 'whatsapp', direction: 'out', outcome: 'no_answer', recordIds: ['r1'] });
    expect(req.request.body.body).toBeUndefined();
    req.flush({ id: 'a1' });
    await f.whenStable();
    expect(text(f)).toBe('');
  });

  it('saves the moment the number was tapped, not the answer time', async () => {
    vi.useFakeTimers({ toFake: ['Date'] });
    const tapped = new Date(2026, 11, 30, 10, 0, 0).getTime();
    vi.setSystemTime(tapped);
    try {
      const f = await render();
      service.arm('r1', 'Mario', 'phone');
      vi.setSystemTime(tapped + 2 * 60 * 60 * 1000);
      leaveAndReturn();
      await f.whenStable();
      button(f, 'Risposto').click();
      const req = http.expectOne((r) => r.url.endsWith('/api/activities') && r.method === 'POST');
      expect(req.request.body.occurredAt).toBe(new Date(tapped).toISOString());
      req.flush({ id: 'a1' });
      await f.whenStable();
    } finally {
      vi.useRealTimers();
    }
  });

  it('keeps the pending call in sessionStorage across a page reload', async () => {
    service.arm('r1', 'Mario', 'phone');
    visibility('hidden');
    reload();
    expect(service.visible()).toBeNull();
    visibility('visible');
    const f = await render();
    await f.whenStable();
    expect(text(f)).toContain("Com'è andata con Mario?");
  });

  it('asks right away when the page reloads while visible', async () => {
    service.arm('r1', 'Mario', 'phone');
    reload();
    expect(service.visible()).not.toBeNull();
    expect(service.visible()?.name).toBe('Mario');
  });

  it('drops a pending call older than four hours', async () => {
    vi.useFakeTimers({ toFake: ['Date'] });
    const tapped = new Date(2026, 11, 30, 8, 0, 0).getTime();
    vi.setSystemTime(tapped);
    try {
      const f = await render();
      service.arm('r1', 'Mario', 'phone');
      vi.setSystemTime(tapped + 4 * 60 * 60 * 1000 + 1);
      leaveAndReturn();
      await f.whenStable();
      expect(service.visible()).toBeNull();
      expect(text(f)).toBe('');
      expect(sessionStorage.length).toBe(0);
    } finally {
      vi.useRealTimers();
    }
  });

  it('does not bring back an expired call after a reload', () => {
    vi.useFakeTimers({ toFake: ['Date'] });
    const tapped = new Date(2026, 11, 30, 8, 0, 0).getTime();
    vi.setSystemTime(tapped);
    try {
      service.arm('r1', 'Mario', 'phone');
      vi.setSystemTime(tapped + 4 * 60 * 60 * 1000 + 1);
      reload();
      expect(service.visible()).toBeNull();
      expect(sessionStorage.length).toBe(0);
    } finally {
      vi.useRealTimers();
    }
  });

  it('never fails when sessionStorage throws', async () => {
    const get = vi.spyOn(window.sessionStorage, 'getItem').mockImplementation(() => {
      throw new Error('no');
    });
    const set = vi.spyOn(window.sessionStorage, 'setItem').mockImplementation(() => {
      throw new Error('no');
    });
    const remove = vi.spyOn(window.sessionStorage, 'removeItem').mockImplementation(() => {
      throw new Error('no');
    });
    try {
      reload();
      const f = await render();
      expect(() => service.arm('r1', 'Mario', 'phone')).not.toThrow();
      expect(() => leaveAndReturn()).not.toThrow();
      await f.whenStable();
      expect(text(f)).toContain("Com'è andata con Mario?");
    } finally {
      get.mockRestore();
      set.mockRestore();
      remove.mockRestore();
    }
  });

  it('stays hidden without write permission on activity', async () => {
    user.set({ permissions: { activity: { read: true, write: false, execute: false, scope: 'ALL' } }, disabledModules: [] });
    const f = await render();
    service.arm('r1', 'Mario', 'phone');
    leaveAndReturn();
    await f.whenStable();
    expect(service.visible()).toBeNull();
    expect(text(f)).toBe('');
  });

  it('asks after WhatsApp even when channel_phone is off', async () => {
    user.set({ permissions: canWrite, disabledModules: ['channel_phone'] });
    const f = await render();
    service.arm('r1', 'Mario', 'whatsapp');
    leaveAndReturn();
    await f.whenStable();
    expect(text(f)).toContain("Com'è andata con Mario?");
  });

  it('stays hidden for a call when channel_phone is off', async () => {
    user.set({ permissions: canWrite, disabledModules: ['channel_phone'] });
    const f = await render();
    service.arm('r1', 'Mario', 'phone');
    leaveAndReturn();
    await f.whenStable();
    expect(service.visible()).toBeNull();
    expect(text(f)).toBe('');
  });

  it('stays hidden for WhatsApp when channel_whatsapp is off', async () => {
    user.set({ permissions: canWrite, disabledModules: ['channel_whatsapp'] });
    const f = await render();
    service.arm('r1', 'Mario', 'whatsapp');
    leaveAndReturn();
    await f.whenStable();
    expect(service.visible()).toBeNull();
    expect(text(f)).toBe('');
  });

  it('hides the bar if the module of the channel is turned off while it is open', async () => {
    const f = await render();
    service.arm('r1', 'Mario', 'whatsapp');
    leaveAndReturn();
    await f.whenStable();
    expect(text(f)).toContain("Com'è andata con Mario?");
    user.update((u) => ({ ...u!, disabledModules: ['channel_whatsapp'] }));
    await f.whenStable();
    expect(service.visible()).toBeNull();
    expect(text(f)).toBe('');
  });

  it('shows one bar at a time, the last call', async () => {
    service.arm('r1', 'Mario', 'phone');
    service.arm('r2', 'Anna', 'phone');
    leaveAndReturn();
    const f = await render();
    expect(f.nativeElement.querySelectorAll('[role=region]').length).toBe(1);
    expect(text(f)).toContain("Com'è andata con Anna?");
    expect(text(f)).not.toContain('Mario');
  });

  it('puts the note before the outcome buttons, which save right away', async () => {
    const f = await render();
    service.arm('r1', 'Mario', 'phone');
    leaveAndReturn();
    await f.whenStable();
    const input = f.nativeElement.querySelector('input') as HTMLInputElement;
    for (const label of ['Risposto', 'Non risponde', 'Richiamare', 'Ignora']) {
      expect(input.compareDocumentPosition(button(f, label)) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    }
  });

  it('closes with Esc and with Ignora without saving anything', async () => {
    const f = await render();
    service.arm('r1', 'Mario', 'phone');
    leaveAndReturn();
    await f.whenStable();
    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    await f.whenStable();
    expect(service.visible()).toBeNull();
    expect(text(f)).toBe('');

    service.arm('r1', 'Mario', 'phone');
    leaveAndReturn();
    await f.whenStable();
    button(f, 'Ignora').click();
    await f.whenStable();
    expect(service.visible()).toBeNull();
    expect(text(f)).toBe('');
  });
});
