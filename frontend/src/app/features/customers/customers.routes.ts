import { Routes } from '@angular/router';

export const customersRoutes: Routes = [
  {
    path: 'customers',
    title: 'route.customers',
    loadComponent: () => import('./customers').then((m) => m.Customers)
  }
];
