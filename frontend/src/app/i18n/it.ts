import { commonIt } from './it/common';
import { shellIt } from './it/shell';
import { authIt } from './it/auth';
import { dashboardIt } from './it/dashboard';
import { recordsIt } from './it/records';
import { importIt } from './it/import';
import { invoicingIt } from './it/invoicing';
import { calendarIt } from './it/calendar';
import { timeIt } from './it/time';
import { campaignsIt } from './it/campaigns';
import { reportsIt } from './it/reports';
import { settingsIt } from './it/settings';
import { workflowsIt } from './it/workflows';
import { preferencesIt } from './it/preferences';
import { publicIt } from './it/public';

// lane: oggi
import { todayIt } from './it/today';

// lane: cronologia

// lane: attivita

// lane: moduli-avvio

// lane: email

// lane: documenti-magazzino

// lane: lista

// lane: incassi

// lane: costruttore

// lane: lingue

// lane: contabilita

// lane: carddav

// lane: registro-demo

// lane: importa

// lane: pacchetti

// Un file per area in i18n/it/ e i18n/en/, con le stesse chiavi; una chiave sta in una sola area (lo controlla i18n.spec.ts).
// Un'area nuova si aggiunge con una riga sotto il commento della propria corsia, qui e in en.ts.
export const it = {
  ...commonIt,
  ...shellIt,
  ...authIt,
  ...dashboardIt,
  ...recordsIt,
  ...importIt,
  ...invoicingIt,
  ...calendarIt,
  ...timeIt,
  ...campaignsIt,
  ...reportsIt,
  ...settingsIt,
  ...workflowsIt,
  ...preferencesIt,
  ...publicIt,

  // lane: oggi
  ...todayIt,

  // lane: cronologia

  // lane: attivita

  // lane: moduli-avvio

  // lane: email

  // lane: documenti-magazzino

  // lane: lista

  // lane: incassi

  // lane: costruttore

  // lane: lingue

  // lane: contabilita

  // lane: carddav

  // lane: registro-demo

  // lane: importa

  // lane: pacchetti
};
