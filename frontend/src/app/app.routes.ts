import { Routes } from '@angular/router';

import { authGuard } from './core/auth.guard';
import { calendarRoutes } from './features/calendar/calendar.routes';
import { campaignsRoutes } from './features/campaigns/campaigns.routes';
import { customersRoutes } from './features/customers/customers.routes';
import { eInvoicesRoutes } from './features/e-invoices/e-invoices.routes';
import { recordsRoutes } from './features/records/records.routes';
import { reportsRoutes } from './features/reports/reports.routes';
import { settingsRoutes } from './features/settings/settings.routes';

// lane: guscio

// lane: oggi
import { todayRoutes } from './features/today/today.routes';

// lane: cronologia

// lane: attivita

// lane: moduli-avvio
import { moduleOffRoutes } from './features/modules/modules.routes';

import { onboardingGuard } from './pages/onboarding/onboarding.guard';

// lane: documenti

// lane: email

// lane: importa

// lane: fatture

// lane: lista

// lane: trattative

// lane: incassi

// lane: costruttore

// lane: calendario

// lane: contabilita

// lane: acquisti-magazzino

// lane: automazioni

// lane: ricorrenze

// lane: carddav

// lane: lingue

// lane: pacchetti

// lane: registro-demo

// lane: notifiche-push

// Routing piatto: la shell (sidebar/topbar) vive nel root app.html in base allo stato di auth,
// quindi qui non c'è un componente layout: le rotte protette sono figlie di un parent pathless
// con l'authGuard e rendono nel <router-outlet> del root
export const routes: Routes = [
  {
    path: 'login',
    title: 'route.login',
    loadComponent: () => import('./pages/login/login').then((m) => m.Login)
  },
  {
    path: 'onboarding',
    title: 'route.onboarding',
    canActivate: [onboardingGuard],
    loadComponent: () => import('./pages/onboarding/onboarding').then((m) => m.Onboarding)
  },
  {
    path: 'register',
    title: 'route.register',
    loadComponent: () => import('./pages/register/register').then((m) => m.Register)
  },
  {
    path: 'verify',
    title: 'route.verify',
    loadComponent: () => import('./pages/verify/verify').then((m) => m.Verify)
  },
  {
    // pubblica: l'invitato arriva qui dal link /invite?token=... copiato dall'admin
    path: 'invite',
    title: 'route.invite',
    loadComponent: () => import('./pages/accept-invite/accept-invite').then((m) => m.AcceptInvite)
  },
  {
    // pubblica: web form di lead capture, condivisibile/incorporabile (tipi con publicForm attivo)
    path: 'f/:objectKey',
    title: 'route.publicForm',
    loadComponent: () => import('./pages/public-form/public-form').then((m) => m.PublicForm)
  },
  {
    path: 'nps/:token',
    title: 'route.nps',
    loadComponent: () => import('./pages/nps-public/nps-public').then((m) => m.NpsPublic)
  },
  {
    path: 'q/:id',
    title: 'route.quote',
    loadComponent: () => import('./pages/quote-accept/quote-accept').then((m) => m.QuoteAccept)
  },
  {
    // portale clienti: fuori dall'authGuard interno, ha il suo login
    path: 'portal',
    children: [
      { path: '', title: 'route.portal', loadComponent: () => import('./pages/portal/portal-home/portal-home').then((m) => m.PortalHome )},
      { path: 'login', title: 'route.portal', loadComponent: () => import('./pages/portal/portal-login/portal-login').then((m) => m.PortalLogin) },
      { path: 'invite', title: 'route.portal', loadComponent: () => import('./pages/portal/portal-login/portal-login').then((m) => m.PortalLogin) },
      { path: 'tickets/:id', title: 'route.portal', loadComponent: () => import('./pages/portal/portal-ticket/portal-ticket').then((m) => m.PortalTicket) }
    ]
  },
  {
    path: '',
    canActivate: [authGuard],
    children: [
      // davanti a tutte: prendono il posto di una pagina solo se il suo modulo è spento
      ...moduleOffRoutes,

      ...reportsRoutes,
      ...settingsRoutes,
      ...calendarRoutes,
      ...campaignsRoutes,
      ...eInvoicesRoutes,

      // Una pagina nuova sta in features/<area>/<area>.routes.ts e qui prende una riga sotto la propria corsia:
      // prima di recordsRoutes, così può sostituire anche un indirizzo come o/invoice/new

      // lane: guscio
      ...customersRoutes,

      // lane: oggi
      ...todayRoutes,

      // lane: cronologia

      // lane: attivita

      // lane: moduli-avvio

      // lane: documenti

      // lane: email

      // lane: importa

      // lane: fatture

      // lane: lista

      // lane: trattative

      // lane: incassi

      // lane: costruttore

      // lane: calendario

      // lane: contabilita

      // lane: acquisti-magazzino

      // lane: automazioni

      // lane: ricorrenze

      // lane: carddav

      // lane: lingue

      // lane: pacchetti

      // lane: registro-demo

      // lane: notifiche-push

      ...recordsRoutes
    ]
  },
  { path: '**', redirectTo: '' }
];
