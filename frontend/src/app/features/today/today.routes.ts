import { Routes } from '@angular/router';

export const todayRoutes: Routes = [
  {
    path: '',
    title: 'route.today',
    loadComponent: () => import('./today').then((m) => m.Today)
  },
  {
    path: 'today/:key',
    title: 'route.today',
    loadComponent: () => import('./today-list').then((m) => m.TodayList)
  }
];
