import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { RecordContext } from '../../core/record-context';
import { AuthService } from '../../services/auth.service';
import { I18nService } from '../../services/i18n';
import { ActivitiesService } from './activities.service';
import { ComposerState } from './composer-state';
import { TimelineStream } from './stream';

const note = (id: string, more = {}) => ({ id, kind: 'note', at: '2026-12-01T09:00:00Z', text: `testo ${id}`, author: 'Anna', files: [], origin: null, data: { mine: true, recordId: 'r1' }, ...more });
const many = (n: number, from = 0) => Array.from({ length: n }, (_, i) => note(`n${from + i}`));

describe('timeline of a record', () => {
  let http: HttpTestingController;
  let f: ComponentFixture<TimelineStream>;
  const el = () => f.nativeElement as HTMLElement;
  const page = () => http.expectOne((r) => r.url.endsWith('/api/records/r1/timeline'));
  const button = (text: string) => [...el().querySelectorAll('button')].find((b) => b.textContent!.trim() === text)!;
  const flush = async (items: object[], nextCursor: string | null = null) => {
    page().flush({ items, nextCursor });
    await f.whenStable();
  };

  beforeEach(async () => {
    TestBed.configureTestingModule({
      imports: [TimelineStream],
      providers: [RecordContext, ComposerState, provideRouter([]), provideHttpClient(), provideHttpClientTesting(), { provide: AuthService, useValue: { user: signal({}) } }]
    });
    TestBed.inject(I18nService).use('it');
    http = TestBed.inject(HttpTestingController);
    const ctx = TestBed.inject(RecordContext);
    ctx.open('company', 'r1');
    f = TestBed.createComponent(TimelineStream);
    f.componentRef.setInput('ctx', ctx);
    f.autoDetectChanges();
    await f.whenStable();
  });

  it('loads one more page only when asked, after the ones it has', async () => {
    await flush(many(30), 'c1');
    button('Carica altri').click();
    const more = page();
    expect(more.request.params.get('cursor')).toBe('c1');
    more.flush({ items: many(5, 30), nextCursor: null });
    await f.whenStable();
    expect(el().querySelectorAll('app-timeline-entry').length).toBe(35);
    expect(button('Carica altri')).toBeUndefined();
  });

  it('reads again after a write, without closing the pages already open', async () => {
    await flush(many(30), 'c1');
    button('Carica altri').click();
    await flush(many(10, 30), null);
    TestBed.inject(ActivitiesService).touch();
    await f.whenStable();
    const again = page();
    expect([again.request.params.get('limit'), again.request.params.has('cursor')]).toEqual(['40', false]);
    // intanto quello che c'era resta
    expect(el().querySelectorAll('app-timeline-entry').length).toBe(40);
  });

  it('asks for the changes only with their filter', async () => {
    const first = page();
    expect(first.request.params.has('kinds')).toBe(false);
    first.flush({ items: [], nextCursor: null });
    await f.whenStable();
    expect(el().textContent).toContain('Ancora niente');
    button('Modifiche').click();
    await f.whenStable();
    const changes = page();
    expect(changes.request.params.get('kinds')).toBe('change');
    changes.flush({ items: [note('m1', { kind: 'change', title: 'Modificato', text: null, data: { action: 'update', changes: [{ field: 'Stato', from: 'Bozza', to: 'Inviato' }] } })], nextCursor: null });
    await f.whenStable();
    // ripiegate: i valori si vedono chiedendoli
    expect(el().textContent).toContain('Stato');
    expect(el().textContent).not.toContain('Bozza');
    button('Mostra i valori').click();
    await f.whenStable();
    expect(el().textContent).toContain('Bozza');
  });

  it('leaves out the updates put back as they were, and still reaches the pages after them', async () => {
    const changes = (n: number, action: string, title: string) => Array.from({ length: n }, (_, i) => note(`${action}${i}`, { kind: 'change', title, text: null, data: { action, changes: [] } }));
    await flush([]);
    button('Modifiche').click();
    await f.whenStable();
    await flush(changes(30, 'update', 'Modificato'), 'c1');
    expect(el().querySelectorAll('app-timeline-entry').length).toBe(0);
    // ce ne sono altre: non è vero che non c'è niente
    expect(el().textContent).not.toContain('Niente con questo filtro');
    button('Carica altri').click();
    await flush(changes(1, 'create', 'Creato'));
    expect([...el().querySelectorAll('app-timeline-entry')].map((e) => e.textContent!.includes('Creato'))).toEqual([true]);
    // rileggendo contano anche quelle che non si vedono, o la pagina già aperta si chiuderebbe
    TestBed.inject(ActivitiesService).touch();
    await f.whenStable();
    expect(page().request.params.get('limit')).toBe('31');
  });

  it('keeps what it has when reading again fails, and offers to try again', async () => {
    await flush(many(2));
    TestBed.inject(ActivitiesService).touch();
    await f.whenStable();
    page().flush({}, { status: 503, statusText: 'x' });
    await f.whenStable();
    expect(el().querySelectorAll('app-timeline-entry').length).toBe(2);
    button('Riprova').click();
    await flush(many(3));
    expect(el().querySelectorAll('app-timeline-entry').length).toBe(3);
  });

  it('corrects an own note in its place, on the record it belongs to', async () => {
    await flush([note('n1', { origin: { id: 'q9', objectKey: 'quote', title: 'PREV-9' }, data: { mine: true, recordId: 'q9' } }), note('n2', { data: { mine: false } })]);
    expect(el().textContent).toContain('PREV-9');
    // solo la propria
    expect([...el().querySelectorAll('button')].filter((b) => b.textContent!.trim() === 'Modifica').length).toBe(1);
    button('Modifica').click();
    await f.whenStable();
    const area = el().querySelector('textarea')!;
    area.value = 'testo nuovo';
    area.dispatchEvent(new Event('input'));
    button('Salva').click();
    const patch = http.expectOne((r) => r.method === 'PATCH');
    expect(patch.request.url).toContain('/api/records/q9/notes/n1');
    expect(patch.request.body).toEqual({ body: 'testo nuovo', customerVisible: false });
    patch.flush({});
    await f.whenStable();
    page();
  });
});
