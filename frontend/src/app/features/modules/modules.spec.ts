import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { of, throwError } from 'rxjs';

import { FieldDef, ObjectType, pointsToOff } from '../../models/object-type';
import { AuthService } from '../../services/auth.service';
import { ObjectTypeService } from '../../services/object-type.service';
import { AppModule, changed, dependents } from './modules.models';
import { moduleOffRoutes } from './modules.routes';

const module = (key: string, requires: string[] = [], enabled = true) => ({ key, requires, enabled }) as AppModule;
const type = (key: string) => ({ key, enabled: true }) as ObjectType;

@Component({ template: '' })
class Page {}

describe('modules', () => {
  it('find who needs a module, also through another one, and only if it is on', () => {
    const all = [module('contacts'), module('accounting', ['payments']), module('invoices', ['contacts']), module('payments', ['invoices']), module('quotes', ['contacts'], false)];
    expect(dependents('invoices', all).map((m) => m.key)).toEqual(['accounting', 'payments']);
    expect(dependents('accounting', all)).toEqual([]);
  });

  it('tell what changed', () => {
    const before = [module('tasks', [], false), module('projects', ['tasks'], false), module('reports')];
    const after = [module('tasks'), module('projects', ['tasks']), module('reports')];
    expect(changed(before, after).map((m) => m.key)).toEqual(['tasks', 'projects']);
  });

  it('hide a field that points to a type that is off, once the types are known', () => {
    const field = (config: FieldDef['config']) => ({ key: 'x', config }) as FieldDef;
    expect(pointsToOff(field({ targetObject: 'project' }), [type('contact')])).toBe(true);
    expect(pointsToOff(field({ targetObject: 'contact' }), [type('contact')])).toBe(false);
    expect(pointsToOff(field({ targetObject: 'project' }), null)).toBe(false);
    expect(pointsToOff(field(null), [])).toBe(false);
  });

  describe('old links', () => {
    const user = signal<{ disabledModules: string[]; permissions?: unknown } | null>(null);
    const title = async (url: string) => {
      const router = TestBed.inject(Router);
      await router.navigateByUrl(url);
      return router.routerState.snapshot.root.firstChild?.routeConfig?.title;
    };

    beforeEach(() => {
      user.set({ disabledModules: ['tasks'] });
      const known = ['contact', 'project'];
      TestBed.configureTestingModule({
        providers: [
          provideRouter([...moduleOffRoutes, { path: '**', title: 'page', component: Page }]),
          { provide: AuthService, useValue: { user, isAuthenticated: () => user() !== null } },
          {
            provide: ObjectTypeService,
            useValue: {
              objects: signal(null),
              load: () => of([type('contact')]),
              getByKey: (key: string) => (known.includes(key) ? of(type(key)) : throwError(() => new Error()))
            }
          }
        ]
      });
    });

    it('say in words that the role cannot read a list', async () => {
      user.set({ disabledModules: [], permissions: { contact: { read: false } } });
      expect(await title('/o/contact')).toBe('route.noAccess');
    });

    it('open the page when its module is on', async () => {
      expect(await title('/reports')).toBe('page');
      expect(await title('/o/contact/1')).toBe('page');
    });

    it('say it is off otherwise', async () => {
      expect(await title('/calendar')).toBe('nav.calendar');
      expect(await title('/o/project')).toBe('route.moduleOff');
      expect(await title('/o/project/1')).toBe('route.moduleOff');
    });

    it('leave alone a type that does not exist, and who has not signed in', async () => {
      expect(await title('/o/nothing')).toBe('page');
      user.set(null);
      expect(await title('/o/project')).toBe('page');
    });
  });
});
