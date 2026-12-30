import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { RecordContext } from '../../core/record-context';
import { IMeResponse } from '../../models/IMeResponse';
import { AuthService } from '../../services/auth.service';
import { I18nService } from '../../services/i18n';
import { ActivitiesService } from './activities.service';
import { Composer } from './composer';
import { ComposerState } from './composer-state';

describe('composer', () => {
  const user = signal<Partial<IMeResponse> | null>(null);
  let http: HttpTestingController;
  let f: ComponentFixture<Composer>;
  const el = () => f.nativeElement as HTMLElement;
  const settle = async () => {
    await f.whenStable();
    // il modulo di una scheda arriva con un import()
    await new Promise((done) => setTimeout(done, 20));
    await f.whenStable();
  };
  const button = (text: string) => [...el().querySelectorAll('button')].find((b) => b.textContent!.trim() === text)!;
  const write = (text: string) => {
    const area = el().querySelector('textarea')!;
    area.value = text;
    area.dispatchEvent(new Event('input'));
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
    TestBed.configureTestingModule({
      imports: [Composer],
      providers: [RecordContext, ComposerState, provideRouter([]), provideHttpClient(), provideHttpClientTesting(), { provide: AuthService, useValue: { user } }]
    });
    TestBed.inject(I18nService).use('it');
    http = TestBed.inject(HttpTestingController);
    await open();
  });

  it('opens on a click, saves a note with Ctrl+Enter and closes', async () => {
    expect(el().querySelector('textarea')).toBeNull();
    button('Nota').click();
    await settle();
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
    button('Nota').click();
    await settle();
    write('a metà');
    await settle();
    await open('r2');
    expect(el().querySelector('textarea')).toBeNull();
    await open('r1');
    expect(el().querySelector('textarea')!.value).toBe('a metà');
    button('Annulla').click();
    await settle();
    await open('r1');
    expect(el().querySelector('textarea')).toBeNull();
  });

  it('does not show a draft to another person on the same browser', async () => {
    button('Nota').click();
    await settle();
    write('a metà');
    await settle();
    user.set({ userId: 'u2' });
    await open('r1');
    expect(el().querySelector('textarea')).toBeNull();
  });

  it('keeps the text when the server refuses it', async () => {
    button('Nota').click();
    await settle();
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

  it('is not there for who can only read', async () => {
    user.set({ userId: 'u1', permissions: { company: { read: true, write: false, execute: false, scope: 'ALL' } } });
    await open();
    expect(el().querySelector('button')).toBeNull();
  });
});
