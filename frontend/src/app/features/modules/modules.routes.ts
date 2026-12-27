import { inject } from '@angular/core';
import { CanMatchFn, Routes } from '@angular/router';
import { catchError, map, of, switchMap } from 'rxjs';

import { PermissionService } from '../../core/permissions';
import { AuthService } from '../../services/auth.service';
import { TranslationKey } from '../../services/i18n';
import { ObjectTypeService } from '../../services/object-type.service';

const PAGES: { path: string; module: string; name: TranslationKey }[] = [
  { path: 'reports', module: 'reports', name: 'nav.reports' },
  { path: 'dashboards', module: 'reports', name: 'nav.reports' },
  { path: 'charts', module: 'reports', name: 'nav.charts' },
  { path: 'campaigns', module: 'marketing', name: 'nav.campaigns' },
  { path: 'surveys', module: 'marketing', name: 'route.npsSurveys' },
  { path: 'calendar', module: 'tasks', name: 'nav.calendar' },
  { path: 'e-invoices', module: 'invoices', name: 'nav.einvoices' }
];

const page = () => import('./module-off').then((m) => m.ModuleOff);

// il tipo esiste ma non è fra quelli accesi. Uno che non esiste resta alla pagina di sempre
const typeOff: CanMatchFn = (_, segments) => {
  // senza accesso decide authGuard
  if (!inject(AuthService).isAuthenticated()) return false;
  const types = inject(ObjectTypeService);
  const key = segments[1].path;
  const loaded = types.objects();
  return (loaded ? of(loaded) : types.load()).pipe(
    switchMap((list) => (list.some((t) => t.key === key) ? of(false) : types.getByKey(key).pipe(map(() => true)))),
    catchError(() => of(false))
  );
};

// il ruolo non legge questo tipo: senza chiedere niente al server, che rifiuterebbe
const unreadable: CanMatchFn = (_, segments) => inject(AuthService).isAuthenticated() && !inject(PermissionService).can(segments[1].path, 'read');

const noAccess = () => import('./no-access').then((m) => m.NoAccess);

// Gli stessi indirizzi delle pagine, da mettere prima di quelle: combaciano solo quando il modulo è spento
export const moduleOffRoutes: Routes = [
  ...PAGES.map(({ path, module, name }) => ({
    path,
    title: name,
    data: { name },
    canMatch: [() => !inject(PermissionService).moduleOn(module)],
    loadComponent: page
  })),
  { path: 'o/:objectKey', title: 'route.moduleOff', canMatch: [typeOff], loadComponent: page },
  { path: 'o/:objectKey/:id', title: 'route.moduleOff', canMatch: [typeOff], loadComponent: page },
  { path: 'o/:objectKey', title: 'route.noAccess', canMatch: [unreadable], loadComponent: noAccess },
  { path: 'o/:objectKey/:id', title: 'route.noAccess', canMatch: [unreadable], loadComponent: noAccess }
];
