import { Routes } from '@angular/router';

export const settingsRoutes: Routes = [
  {
    path: 'settings',
    title: 'route.settings',
    loadComponent: () => import('../../pages/settings/settings').then((m) => m.Settings)
  },
  {
    path: 'preferences',
    title: 'route.preferences',
    loadComponent: () => import('../../pages/preferences/preferences').then((m) => m.Preferences)
  }
];
