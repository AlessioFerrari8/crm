import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Route } from '@angular/router';

import { routes } from '../app.routes';
import { IMeResponse } from '../models/IMeResponse';
import { ObjectType } from '../models/object-type';
import { AuthService } from '../services/auth.service';
import { ObjectTypeService } from '../services/object-type.service';
import { NAV_ITEMS, NavService } from './nav';

const type = (key: string, enabled = true) => ({ id: key, key, label: key, pluralLabel: `${key}s`, icon: null, color: null, enabled }) as unknown as ObjectType;
const read = { read: true, write: false, execute: false, scope: 'ALL' as const };

describe('menu', () => {
  const user = signal<Partial<IMeResponse> | null>({});
  const objects = signal<ObjectType[] | null>(null);
  let nav: NavService;

  beforeEach(() => {
    user.set({});
    objects.set([type('contact'), type('invoice'), type('goal', false)]);
    TestBed.configureTestingModule({
      providers: [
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
});
