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

// lane: guscio
import { customersIt } from './it/customers';

// lane: oggi
import { todayIt } from './it/today';
import { modulesIt } from './it/modules';
import { setupIt } from './it/setup';

// lane: cronologia
import { phoneIt } from './it/phone';
import { timelineIt } from './it/timeline';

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

  // lane: guscio
  ...customersIt,

  // lane: oggi
  ...todayIt,

  // lane: cronologia
  ...phoneIt,
  ...timelineIt,

  // lane: attivita

  // lane: moduli-avvio
  ...modulesIt,
  ...setupIt,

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
};
