import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Route, Router } from '@angular/router';

import { routes } from '../app.routes';
import { IMeResponse } from '../models/IMeResponse';
import { ObjectType } from '../models/object-type';
import { AuthService } from '../services/auth.service';
import { ObjectTypeService } from '../services/object-type.service';
import { NAV_ITEMS, NavService } from './nav';

const type = (key: string, enabled = true, more: Partial<ObjectType> = {}) =>
  ({ id: key, key, label: key, pluralLabel: `${key}s`, icon: null, color: null, enabled, ...more }) as unknown as ObjectType;
const read = { read: true, write: false, execute: false, scope: 'ALL' as const };

describe('menu', () => {
  const user = signal<Partial<IMeResponse> | null>({});
  const objects = signal<ObjectType[] | null>(null);
  let nav: NavService;

  beforeEach(() => {
    localStorage.clear();
    user.set({});
    objects.set([type('contact'), type('invoice'), type('goal', false)]);
    TestBed.configureTestingModule({
      providers: [
        provideRouter([{ path: '**', children: [] }]),
        { provide: AuthService, useValue: { user } },
        { provide: ObjectTypeService, useValue: { objects } }
      ]
    });
    nav = TestBed.inject(NavService);
  });

  it('has unique ids and only pages that exist', () => {
    const ids = NAV_ITEMS.map((i) => i.id);
    expect(new Set(ids).size).toBe(ids.length);
    const paths = routes.find((r) => r.canActivate)!.children!.map((r: Route) => `/${r.path}`);
    expect(NAV_ITEMS.filter((i) => !paths.includes(i.route)).map((i) => i.route)).toEqual([]);
  });

  it('shows the enabled types and every page when the server sends no permissions', () => {
    expect(nav.types().map((t) => [t.label, t.route])).toEqual([['contacts', '/o/contact'], ['invoices', '/o/invoice']]);
    expect(nav.pages().map((p) => p.id)).toEqual([...NAV_ITEMS].sort((a, b) => a.order - b.order).map((i) => i.id));
  });

  it('leaves out what the user may not read', () => {
    user.set({ permissions: { contact: read, chart: read } });
    expect(nav.types().map((t) => t.id)).toEqual(['contact']);
    const pages = nav.pages().map((p) => p.id);
    expect(pages).toContain('reports');
    expect(pages).toContain('settings');
    expect(pages).not.toContain('e-invoices');
    expect(pages).not.toContain('campaigns');
  });

  describe('sections', () => {
    const ids = () => Object.fromEntries(nav.sections().map((s) => [s.id, s.entries.map((e) => e.id)]));

    it('groups the types, by their key when the server does not say', () => {
      objects.set([type('contact'), type('invoice'), type('thing'), type('boat', true, { navGroup: 'stock' }), type('pipeline', true, { menuVisible: false })]);
      expect(ids()['customers']).toContain('contact');
      expect(ids()['money']).toContain('invoice');
      expect(ids()['other']).toContain('thing');
      expect(ids()['stock']).toEqual(['boat']);
      expect(JSON.stringify(ids())).not.toContain('pipeline');
    });

    it('does not show a group with nothing to read', () => {
      user.set({ permissions: { contact: read } });
      expect(ids()['customers']).toContain('contact');
      expect(ids()['money']).toBeUndefined();
      expect(ids()['sales']).toBeUndefined();
    });

    it('keeps the types never used in "other" where there is data already', async () => {
      objects.set([type('contact', true, { hasRecords: true }), type('invoice', true, { hasRecords: false })]);
      expect(ids()['other']).toContain('invoice');
      await TestBed.inject(Router).navigateByUrl('/o/invoice');
      expect(ids()['money']).toContain('invoice');
    });

    it('leaves every type in its group on a new installation, also after the first record', () => {
      objects.set([type('contact', true, { hasRecords: false }), type('invoice', true, { hasRecords: false })]);
      TestBed.tick();
      expect(ids()['money']).toContain('invoice');
      objects.set([type('contact', true, { hasRecords: true }), type('invoice', true, { hasRecords: false })]);
      expect(ids()['money']).toContain('invoice');
    });
  });

  it('leaves out the pages of a module that is off', () => {
    user.set({ disabledModules: ['reports', 'marketing', 'tasks', 'invoices'] });
    expect(nav.pages().map((p) => p.id)).toEqual(['home', 'customers', 'duplicates', 'settings']);
  });

  it('shows the products only when a module uses them', () => {
    objects.set([type('product')]);
    user.set({ disabledModules: ['quotes', 'invoices'] });
    expect(nav.types().map((t) => t.id)).toEqual(['product']);
    user.set({ disabledModules: ['invoices', 'quotes', 'stock'] });
    expect(nav.types()).toEqual([]);
  });

  describe('chosen by the firm', () => {
    const menu = (first: string[], other: string[] = []) => ({ first: first.map((id) => ({ id })), other: other.map((id) => ({ id })) });
    const ids = () => nav.sections().map((s) => [s.id, ...s.entries.map((e) => e.id)]);

    it('keeps the groups until there is a menu', () => {
      user.set({ menu: null });
      expect(nav.sections().map((s) => s.id)).toContain('money');
      expect(nav.canArrange()).toBe(false);
    });

    it('has two levels, in the order that was chosen', () => {
      user.set({ menu: menu(['home', 'invoice', 'customers'], ['duplicates', 'contact']) });
      expect(ids()).toEqual([['first', 'invoice', 'customers'], ['other', 'duplicates', 'contact']]);
      expect(nav.sections()[0].entries.map((e) => e.route)).toEqual(['/o/invoice', '/customers']);
      expect(nav.canArrange()).toBe(true);
    });

    it('skips what is off, unknown or not readable', () => {
      user.set({ disabledModules: ['marketing'], permissions: { contact: read, campaign: read }, menu: menu(['campaigns', 'goal', 'nothing', 'invoice', 'contact']) });
      expect(ids()).toEqual([['first', 'contact']]);
    });

    it('is arranged only by who may change the modules', () => {
      user.set({ permissions: { contact: read, module: read }, menu: menu(['contact']) });
      expect(nav.canArrange()).toBe(false);
      user.set({ permissions: { contact: read, module: { ...read, write: true } }, menu: menu(['contact']) });
      expect(nav.canArrange()).toBe(true);
    });
  });
});
