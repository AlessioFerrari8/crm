import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router, UrlTree } from '@angular/router';

import { settingsRoutes } from '../features/settings/settings.routes';
import { IMeResponse } from '../models/IMeResponse';
import { AuthService } from '../services/auth.service';
import { SETTINGS_PAGES, SettingsPagesService } from './settings-pages';

@Component({ template: '' })
class Blank {}

describe('settings pages', () => {
  const user = signal<Partial<IMeResponse> | null>({ roles: ['owner'] });
  const visible = () => TestBed.inject(SettingsPagesService).groups().map((g) => [g.group, ...g.pages.map((p) => p.path)]);

  beforeEach(() => {
    user.set({ roles: ['owner'] });
    TestBed.configureTestingModule({
      providers: [
        { provide: AuthService, useValue: { user } },
        provideRouter([{ path: 'settings/preferences', component: Blank }, ...settingsRoutes])
      ]
    });
  });

  it('are the ten tabs of before, plus the modules and the preferences', () => {
    expect(visible()).toEqual([
      ['company', 'company', 'audit'],
      ['people', 'users', 'roles'],
      ['customise', 'objects', 'workflows', 'pdf', 'modules'],
      ['connections', 'mailboxes', 'apikeys', 'webhooks'],
      ['me', 'preferences']
    ]);
    expect(new Set(SETTINGS_PAGES.map((p) => p.path)).size).toBe(SETTINGS_PAGES.length);
  });

  it('show the company only to who runs it', () => {
    user.set({ roles: ['sales'] });
    expect(visible()[0]).toEqual(['company', 'audit']);
  });

  it('leave the preferences to who can read nothing else', () => {
    user.set({ roles: ['viewer'], permissions: {} });
    expect(visible()).toEqual([['me', 'preferences']]);
  });

  it('show who can only read no page made to change things', () => {
    const readOnly = { read: true, write: false, execute: false };
    user.set({ roles: ['viewer'], permissions: { user: readOnly, page: readOnly, workflow: readOnly, apikey: readOnly } as unknown as IMeResponse['permissions'] });
    expect(visible()).toEqual([['company', 'audit'], ['me', 'preferences']]);
  });

  it('send back to the list who opens the address of a closed page', () => {
    user.set({ roles: ['viewer'], permissions: {} });
    const route = settingsRoutes[0].children!.find((r) => r.path === 'users')!;
    const answer = TestBed.runInInjectionContext(() => (route.canActivate![0] as () => boolean | UrlTree)());
    expect(String(answer)).toBe('/settings');
  });

  it('keep what Google adds to the old address of the preferences', async () => {
    const router = TestBed.inject(Router);
    await router.navigateByUrl('/preferences?calendar=connected');
    expect(router.url).toBe('/settings/preferences?calendar=connected');
  });
});
