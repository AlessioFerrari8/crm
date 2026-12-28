import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';

import { IMeResponse } from '../models/IMeResponse';
import { AuthService } from '../services/auth.service';
import { PermissionService } from './permissions';

describe('PermissionService', () => {
  const user = signal<Partial<IMeResponse> | null>(null);
  let service: PermissionService;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [{ provide: AuthService, useValue: { user } }] });
    service = TestBed.inject(PermissionService);
  });

  it('allows everything when the server does not send the permissions', () => {
    user.set({ name: 'Anna' });
    expect(service.can('invoice', 'write')).toBe(true);
    expect(service.moduleOn('payments')).toBe(true);
  });

  it('follows the permissions of the server', () => {
    user.set({ permissions: { invoice: { read: true, write: false, execute: false, scope: 'OWN' } }, disabledModules: ['payments'] });
    expect(service.can('invoice', 'read')).toBe(true);
    expect(service.can('invoice', 'write')).toBe(false);
    expect(service.can('user', 'read')).toBe(false);
    expect(service.moduleOn('payments')).toBe(false);
    expect(service.moduleOn('accounting')).toBe(true);
  });

  it('with own-only scope only the owner can delete, restore or purge', () => {
    user.set({ userId: 'u1', permissions: { task: { read: true, write: true, execute: false, scope: 'OWN' } } });
    expect(service.canRemove('task', 'u1')).toBe(true);
    expect(service.canRemove('task', 'u2')).toBe(false);
    expect(service.canRemove('task', null)).toBe(false);
  });

  it('with all scope anyone who can write can remove, and without write nobody can', () => {
    user.set({
      userId: 'u1',
      permissions: {
        task: { read: true, write: true, execute: false, scope: 'ALL' },
        note: { read: true, write: false, execute: false, scope: 'OWN' }
      }
    });
    expect(service.canRemove('task', 'u2')).toBe(true);
    expect(service.canRemove('note', 'u1')).toBe(false);
    expect(service.canRemove('other', 'u1')).toBe(false);
  });

  it('without permissions from an older server allows removal as before', () => {
    user.set({ name: 'Anna' });
    expect(service.canRemove('task', 'u2')).toBe(true);
  });
});
