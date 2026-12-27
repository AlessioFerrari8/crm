import { Routes } from '@angular/router';

export const reportsRoutes: Routes = [
  {
    path: 'charts',
    title: 'route.charts',
    loadComponent: () => import('../../pages/charts/charts').then((m) => m.Charts)
  },
  {
    path: 'dashboards',
    title: 'route.dashboard',
    loadComponent: () => import('../../pages/dashboard-tabs/dashboard-tabs').then((m) => m.DashboardTabs)
  },
  {
    path: 'reports',
    title: 'route.reports',
    loadComponent: () => import('../../pages/reports/reports').then((m) => m.Reports)
  }
];
