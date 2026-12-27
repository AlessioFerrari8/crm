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
});
