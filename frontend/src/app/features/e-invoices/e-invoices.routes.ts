import { Routes } from '@angular/router';

export const eInvoicesRoutes: Routes = [
  {
    path: 'e-invoices',
    title: 'route.einvoices',
    loadComponent: () => import('../../pages/e-invoices/e-invoices').then((m) => m.EInvoices)
  }
];
