import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';

import { IMeResponse } from '../models/IMeResponse';
import { AuthService } from '../services/auth.service';
import { RECORD_ACTIONS } from './record-actions';
import { RECORD_BLOCKS } from './record-blocks';
import { RecordContext } from './record-context';

describe('record page', () => {
  const user = signal<Partial<IMeResponse> | null>({});
  let ctx: RecordContext;
  let http: HttpTestingController;

  const answer = (title: string, data: Record<string, unknown> = {}, ownerId: string | null = 'u1') => ({ record: { id: 'r1', title, data, ownerId }, outgoing: [], incoming: [], relationTitles: {} });
  const recordCall = () => http.expectOne((r) => r.method === 'GET' && r.url.includes('/api/records/') && r.url.endsWith('/r1'));
  const open = (key: string, data?: Record<string, unknown>, ownerId?: string | null) => {
    ctx.open(key, 'r1');
    http.expectOne((r) => r.url.endsWith(`/api/objects/${key}`)).flush({ key, fields: [] });
    recordCall().flush(answer('Uno', data, ownerId));
  };

  beforeEach(() => {
    user.set({});
    TestBed.configureTestingModule({
      providers: [RecordContext, provideHttpClient(), provideHttpClientTesting(), { provide: AuthService, useValue: { user } }]
    });
    ctx = TestBed.inject(RecordContext);
    http = TestBed.inject(HttpTestingController);
  });

  describe('RecordContext', () => {
    it('keeps the record in place while it is read again', () => {
      open('invoice');
      expect(ctx.loading()).toBe(false);
      ctx.reload();
      expect(ctx.loading()).toBe(false);
      expect(ctx.record()?.title).toBe('Uno');
      recordCall().flush(answer('Due'));
      expect(ctx.record()?.title).toBe('Due');
    });

    it('keeps what it has when reading again fails, not when the record is gone', () => {
      open('invoice');
      ctx.reload();
      recordCall().flush({}, { status: 503, statusText: 'x' });
      expect(ctx.record()?.title).toBe('Uno');
      ctx.reload();
      recordCall().flush({}, { status: 404, statusText: 'x' });
      expect(ctx.record()).toBeNull();
    });

    it('with own-only scope an assignee edits an assigned record but cannot delete it', () => {
      user.set({ userId: 'me', permissions: { task: { read: true, write: true, execute: false, scope: 'OWN' } } });
      open('task', {}, 'other');
      expect(ctx.editable()).toBe(true);
      expect(ctx.removable()).toBe(false);
      expect(RECORD_ACTIONS.filter((a) => a.when(ctx)).map((a) => a.id)).not.toContain('delete');
      expect(RECORD_ACTIONS.filter((a) => a.when(ctx)).map((a) => a.id)).toContain('edit');
    });

    it('with own-only scope the owner can delete their record', () => {
      user.set({ userId: 'me', permissions: { task: { read: true, write: true, execute: false, scope: 'OWN' } } });
      open('task', {}, 'me');
      expect(ctx.removable()).toBe(true);
      expect(RECORD_ACTIONS.filter((a) => a.when(ctx)).map((a) => a.id)).toContain('delete');
    });

    it('with all scope another owner record can still be deleted', () => {
      user.set({ userId: 'me', permissions: { task: { read: true, write: true, execute: false, scope: 'ALL' } } });
      open('task', {}, 'other');
      expect(ctx.removable()).toBe(true);
      expect(RECORD_ACTIONS.filter((a) => a.when(ctx)).map((a) => a.id)).toContain('delete');
    });

    it('starts again with another record', () => {
      open('invoice');
      ctx.editing.set(true);
      ctx.open('invoice', 'r2');
      expect([ctx.loading(), ctx.record(), ctx.editing(), ctx.recordId()]).toEqual([true, null, false, 'r2']);
    });

    it('a superseded quote is read only, also for who can write', () => {
      open('quote');
      expect(ctx.editable()).toBe(true);
      ctx.reload();
      const next = answer('Uno');
      recordCall().flush({ ...next, record: { ...next.record, status: 'superseded' } });
      expect([ctx.canWrite(), ctx.editable()]).toEqual([true, false]);
      expect(RECORD_ACTIONS.filter((a) => a.when(ctx)).map((a) => a.id)).not.toContain('edit');
    });

    it('patch sends only the given fields, then reads the record again', () => {
      open('invoice');
      ctx.patch({ number: '7' }, { ownerId: 'u2' }).subscribe();
      const call = http.expectOne((r) => r.method === 'PATCH');
      expect(call.request.body).toEqual({ ownerId: 'u2', data: { number: '7' } });
      call.flush({});
      recordCall().flush(answer('Due'));
      expect(ctx.record()?.title).toBe('Due');
    });
  });

  describe('registries', () => {
    const blocks = () => RECORD_BLOCKS.filter((b) => b.when(ctx)).sort((a, b) => a.order - b.order).map((b) => b.type);
    const actions = () => RECORD_ACTIONS.filter((a) => a.when(ctx)).map((a) => a.id);

    it('have unique ids', () => {
      expect(new Set(RECORD_BLOCKS.map((b) => b.type)).size).toBe(RECORD_BLOCKS.length);
      expect(new Set(RECORD_ACTIONS.map((a) => a.id)).size).toBe(RECORD_ACTIONS.length);
    });

    it('give a contact its timeline in the middle and its fields on the side', () => {
      open('contact');
      expect(blocks()).toEqual(['customer-fields', 'related', 'links', 'timeline', 'time', 'files']);
      expect(RECORD_BLOCKS.filter((b) => b.when(ctx) && b.area === 'main').map((b) => b.type)).toEqual(['timeline']);
      expect(actions()).toEqual(['duplicate', 'edit', 'delete']);
    });

    it('give a quote its lines and the way to an order', () => {
      open('quote');
      expect(blocks()).toEqual(['fields', 'related', 'links', 'lines', 'timeline', 'time', 'files']);
      expect(actions()).toEqual(['duplicate', 'edit', 'delete', 'print', 'accept-link', 'revise', 'to-order']);
    });

    it('lead from a converted quote to its order, only to who can read it', () => {
      const order = () => http.expectOne((r) => r.url.endsWith('/quote/r1/order'));
      open('quote');
      order().flush({ converted: true, id: 'o1' });
      expect(actions()).not.toContain('to-order');
      expect(actions()).toContain('open-order');
      ctx.reload();
      recordCall().flush(answer('Uno'));
      order().flush({ converted: true, id: null });
      expect(actions()).not.toContain('to-order');
      expect(actions()).not.toContain('open-order');
    });

    it('hide the hours from who cannot read them', () => {
      user.set({ permissions: { contact: { read: true, write: true, execute: false, scope: 'ALL' } } });
      open('contact');
      expect(blocks()).not.toContain('time');
    });

    it('do not offer the acceptance link of an accepted quote', () => {
      open('quote', { acceptedAt: '2026-12-01T10:00:00Z' });
      expect(actions()).not.toContain('accept-link');
    });

    it('give an invoice the e-invoice', () => {
      open('invoice');
      expect(blocks()).toContain('e-invoice');
      expect(actions()).toEqual(['duplicate', 'edit', 'delete', 'print', 'e-invoice']);
    });

    it('leave only the reading actions to who cannot write', () => {
      user.set({ permissions: { quote: { read: true, write: false, execute: false, scope: 'ALL' } } });
      open('quote');
      expect(actions()).toEqual(['print']);
    });
  });
});
