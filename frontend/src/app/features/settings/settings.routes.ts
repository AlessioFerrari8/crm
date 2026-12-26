import { inject } from '@angular/core';
import { Router, Routes } from '@angular/router';

import { SETTINGS_PAGES, SettingsPagesService } from '../../core/settings-pages';

export const settingsRoutes: Routes = [
  {
    path: 'settings',
    title: 'route.settings',
    loadComponent: () => import('../../pages/settings/settings').then((m) => m.Settings),
    children: SETTINGS_PAGES.map((page) => ({
      path: page.path,
      title: page.labelKey,
      canActivate: [() => inject(SettingsPagesService).canOpen(page) || inject(Router).parseUrl('/settings')],
      loadComponent: page.load
    }))
  },
  // Google torna qui con ?calendar=...: scritto senza la / iniziale, il redirect tiene i parametri
  { path: 'preferences', redirectTo: 'settings/preferences' }
];
