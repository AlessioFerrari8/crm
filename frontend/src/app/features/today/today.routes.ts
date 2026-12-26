import { Routes } from '@angular/router';

export const todayRoutes: Routes = [
  {
    path: '',
    title: 'route.dashboard',
    loadComponent: () => import('../../pages/dashboard/dashboard').then((m) => m.Dashboard)
  }
];
