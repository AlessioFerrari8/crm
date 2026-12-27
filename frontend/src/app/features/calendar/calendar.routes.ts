import { Routes } from '@angular/router';

export const calendarRoutes: Routes = [
  {
    path: 'calendar',
    title: 'route.calendar',
    loadComponent: () => import('../../pages/calendar/calendar').then((m) => m.Calendar)
  }
];
