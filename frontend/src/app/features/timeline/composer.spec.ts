import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, ParamMap, provideRouter, Router } from '@angular/router';
import { BehaviorSubject } from 'rxjs';

import { RecordContext } from '../../core/record-context';
import { IMeResponse } from '../../models/IMeResponse';
import { AuthService } from '../../services/auth.service';
import { I18nService } from '../../services/i18n';
import { ActivitiesService } from './activities.service';
import { Composer } from './composer';
import { ComposerState } from './composer-state';

describe('composer', () => {
  const user = signal<Partial<IMeResponse> | null>(null);
  const asked = new BehaviorSubject<ParamMap>(convertToParamMap({}));
  const route = { snapshot: { paramMap: convertToParamMap({ id: 'r1' }) }, queryParamMap: asked };
  let http: HttpTestingController;
  let f: ComponentFixture<Composer>;
  const el = () => f.nativeElement as HTMLElement;
  const settle = () => f.whenStable();
  const button = (text: string) => [...el().querySelectorAll('button')].find((b) => b.textContent!.trim() === text)!;
  const type = (field: HTMLInputElement | HTMLTextAreaElement, text: string) => {
    field.value = text;
    field.dispatchEvent(new Event('input'));
  };
  const write = (text: string) => type(el().querySelector('textarea')!, text);
  // il modulo di una scheda arriva con un import()
  const formOf = async (tab: string) => {
    await vi.waitFor(() => expect(el().querySelector(`app-${tab}-form`)).not.toBeNull());
    await settle();
  };
  const openTab = async (name: string, tab: string) => {
    button(name).click();
    await formOf(tab);
  };
  const open = async (recordId = 'r1') => {
    const ctx = TestBed.inject(RecordContext);
    ctx.open('company', recordId);
    f?.destroy();
    f = TestBed.createComponent(Composer);
    f.componentRef.setInput('ctx', ctx);
    f.autoDetectChanges();
    await settle();
  };

  beforeEach(async () => {
    localStorage.clear();
    user.set({ userId: 'u1' });
    asked.next(convertToParamMap({}));
    TestBed.configureTestingModule({
      imports: [Composer],
      providers: [RecordContext, ComposerState, provideRouter([]), provideHttpClient(), provideHttpClientTesting(), { provide: AuthService, useValue: { user } }, { provide: ActivatedRoute, useValue: route }]
    });
    TestBed.inject(I18nService).use('it');
    http = TestBed.inject(HttpTestingController);
    await open();
  });

  it('opens on a click, saves a note with Ctrl+Enter and closes', async () => {
    expect(el().querySelector('textarea')).toBeNull();
    await openTab('Nota', 'note');
    write('  chiamare di sera ');
    el().querySelector('textarea')!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', ctrlKey: true, bubbles: true }));
    const post = http.expectOne((r) => r.url.endsWith('/api/records/r1/notes'));
    expect(post.request.body).toEqual({ body: 'chiamare di sera', customerVisible: false });
    post.flush({});
    await settle();
    expect(el().querySelector('textarea')).toBeNull();
    expect(TestBed.inject(ActivitiesService).changed()).toBe(1);
    expect(localStorage.length).toBe(1); // la lingua: la bozza non c'è più
  });

  it('keeps the draft of each record until it is saved or cancelled', async () => {
    await openTab('Nota', 'note');
    write('a metà');
    await settle();
    await open('r2');
    expect(el().querySelector('textarea')).toBeNull();
    await open('r1');
    await formOf('note');
    expect(el().querySelector('textarea')!.value).toBe('a metà');
    button('Annulla').click();
    await settle();
    await open('r1');
    expect(el().querySelector('textarea')).toBeNull();
  });

  it('does not show a draft to another person on the same browser', async () => {
    await openTab('Nota', 'note');
    write('a metà');
    await settle();
    user.set({ userId: 'u2' });
    await open('r1');
    expect(el().querySelector('textarea')).toBeNull();
  });

  it('keeps the text when the server refuses it', async () => {
    await openTab('Nota', 'note');
    write('due righe');
    await settle();
    button('Salva nota').click();
    http.expectOne((r) => r.method === 'POST').flush({}, { status: 500, statusText: 'x' });
    await settle();
    expect(el().querySelector('textarea')!.value).toBe('due righe');
    button('Salva nota').click();
    http.expectOne((r) => r.method === 'POST').flush({});
    await settle();
    expect(el().querySelector('textarea')).toBeNull();
  });

  it('saves a call with its follow-up, with the only person of the company', async () => {
    await openTab('Chiamata', 'call');
    http.expectOne((r) => r.url.endsWith('/contact/query')).flush({ items: [{ id: 'anna', title: 'Anna Bertolini' }], total: 1 });
    await settle();
    expect(el().querySelector('select')!.value).toBe('anna');
    write('vuole lo sconto');
    button('Richiamare').click();
    await settle();
    const next = [...el().querySelectorAll('input')].find((i) => i.maxLength === 255)!;
    expect(next.value).toBe('Richiamare Anna Bertolini');
    type(next, 'inviare preventivo');
    await settle();
    el().querySelector('form')!.requestSubmit();
    const post = http.expectOne((r) => r.url.endsWith('/api/activities'));
    expect(post.request.body).toMatchObject({ kind: 'call', outcome: 'call_back', recordIds: ['anna', 'r1'], body: 'vuole lo sconto', nextTask: { title: 'inviare preventivo' } });
    post.flush({});
    await settle();
    expect(el().querySelector('form')).toBeNull();
  });

  it('takes back the proposed call when the outcome changes, not what was typed', async () => {
    const next = () => [...el().querySelectorAll('input')].find((i) => i.maxLength === 255)!;
    await openTab('Chiamata', 'call');
    button('Richiamare').click();
    await settle();
    expect(next().value).toContain('Richiamare');
    button('Risposto').click();
    await settle();
    expect(next().value).toBe('');
    type(next(), 'inviare listino');
    button('Non risponde').click();
    await settle();
    expect(next().value).toBe('inviare listino');
  });

  it('opens on what the address asks, only for its record, and cleans the address', async () => {
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    asked.next(convertToParamMap({ log: 'call' }));
    await settle();
    expect(button('Chiamata').getAttribute('aria-pressed')).toBe('true');
    expect(navigate.mock.lastCall?.[1]).toMatchObject({ queryParams: { log: null, event: null }, replaceUrl: true });
    // mentre si passa a un altro record c'è ancora questo compositore: non tocca a lui
    navigate.mockClear();
    route.snapshot.paramMap = convertToParamMap({ id: 'r2' });
    asked.next(convertToParamMap({ log: 'task' }));
    await settle();
    expect(navigate).not.toHaveBeenCalled();
    expect(button('Chiamata').getAttribute('aria-pressed')).toBe('true');
    route.snapshot.paramMap = convertToParamMap({ id: 'r1' });
  });

  it('drops the tabs of a module that is off, or without the permission', async () => {
    const tabs = () => [...el().querySelectorAll('button')].map((b) => b.textContent!.trim());
    expect(tabs()).toEqual(['Nota', 'Chiamata', 'Riunione', 'Messaggio', 'Attività']);
    user.set({ userId: 'u1', disabledModules: ['channel_phone', 'channel_whatsapp', 'tasks'] });
    await settle();
    expect(tabs()).toEqual(['Nota', 'Riunione']);
    const own = { read: true, write: true, execute: false, scope: 'ALL' as const };
    user.set({ userId: 'u1', permissions: { company: own, activity: { ...own, write: false }, task: own } });
    await settle();
    expect(tabs()).toEqual(['Nota', 'Attività']);
  });

  it('puts a meeting to come in the calendar and tells how a past one went', async () => {
    http.expectOne((r) => r.url.endsWith('/records/company/r1')).flush({ record: { id: 'r1', title: 'Rossi srl', data: {} }, outgoing: [], incoming: [] });
    await openTab('Riunione', 'meeting');
    http.expectOne((r) => r.url.endsWith('/contact/query')).flush({ items: [{ id: 'anna', title: 'Anna Bertolini' }, { id: 'ugo', title: 'Ugo' }], total: 2 });
    const when = el().querySelector<HTMLInputElement>('input[type=datetime-local]')!;
    const move = async (value: string) => {
      when.value = value;
      when.dispatchEvent(new Event('change'));
      await settle();
    };
    await move('2020-03-02T10:00');
    expect(el().querySelector('textarea')!.placeholder).toBe('Com\'è andata?');
    expect(button('Salva riunione')).toBeDefined();
    await move('2999-03-02T10:00');
    write('i prezzi');
    button('Metti in calendario').click();
    const post = http.expectOne((r) => r.method === 'POST' && r.url.endsWith('/api/records/calendar_event'));
    expect(post.request.body.data).toMatchObject({ title: 'Riunione con Rossi srl', description: 'i prezzi', assignee: 'u1' });
    post.flush({});
    await settle();
    expect(el().querySelector('form')).toBeNull();
  });

  it('writes the outcome of a calendar event, that already says when it was and how long', async () => {
    TestBed.inject(ComposerState).show('meeting', 'ev1');
    await formOf('meeting');
    // si scrive subito, anche se l'evento non è ancora arrivato
    const text = el().querySelector('textarea')!;
    expect(text.hasAttribute('data-first')).toBe(true);
    expect(el().querySelectorAll('[data-first]').length).toBe(1);
    http.expectOne((r) => r.url.endsWith('/calendar_event/ev1')).flush({ record: { id: 'ev1', title: 'Demo', data: { start: '2026-12-01T09:00:00Z', end: '2026-12-01T09:45:00Z' } } });
    await settle();
    expect(el().textContent).toContain('Demo');
    expect(el().querySelector('textarea')).toBe(text);
    write('piace');
    await settle();
    button('Salva riunione').click();
    expect(http.expectOne((r) => r.url.endsWith('/api/activities')).request.body).toEqual({ kind: 'meeting', outcome: 'done', eventId: 'ev1', body: 'piace', durationMin: 45 });
  });

  it('splits a pasted conversation by day, saves the chosen ones and keeps those that failed', async () => {
    await openTab('Messaggio', 'message');
    const paste = Object.assign(new Event('paste', { bubbles: true, cancelable: true }), {
      clipboardData: { getData: () => '01/03/26, 10:32 - Mario: ciao\n02/03/26, 09:00 - Mario: eccomi\n03/03/26, 09:30 - Anna: bene' }
    });
    el().querySelector('textarea')!.dispatchEvent(paste);
    await settle();
    expect(paste.defaultPrevented).toBe(true);
    const boxes = () => [...el().querySelectorAll<HTMLInputElement>('input[type=checkbox]')];
    expect(boxes().length).toBe(3);
    boxes()[1].click();
    await settle();
    button('Salva conversazione').click();
    const next = () => http.expectOne((r) => r.url.endsWith('/api/activities'));
    const first = next();
    expect(first.request.body).toMatchObject({ kind: 'chat', channel: 'whatsapp', body: '10:32 Mario: ciao' });
    first.flush({});
    next().flush({}, { status: 500, statusText: 'x' });
    await settle();
    // il primo è salvato e non si salva due volte
    expect(el().textContent).not.toContain('ciao');
    button('Salva conversazione').click();
    const again = next();
    expect(again.request.body.body).toBe('09:30 Anna: bene');
    again.flush({});
    await settle();
    expect(el().querySelector('form')).toBeNull();
  });

  it('is not there for who can only read', async () => {
    user.set({ userId: 'u1', permissions: { company: { read: true, write: false, execute: false, scope: 'ALL' } } });
    await open();
    expect(el().querySelector('button')).toBeNull();
  });
});
