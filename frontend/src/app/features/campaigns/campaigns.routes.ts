import { Routes } from '@angular/router';

export const campaignsRoutes: Routes = [
  {
    path: 'surveys',
    title: 'route.npsSurveys',
    loadComponent: () => import('../../pages/nps/nps').then((m) => m.Nps)
  },
  {
    path: 'campaigns',
    title: 'route.campaigns',
    loadComponent: () => import('../../pages/campaigns/campaigns').then((m) => m.Campaigns)
  }
];
