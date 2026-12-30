import { commonEn } from './en/common';
import { shellEn } from './en/shell';
import { authEn } from './en/auth';
import { dashboardEn } from './en/dashboard';
import { recordsEn } from './en/records';
import { importEn } from './en/import';
import { invoicingEn } from './en/invoicing';
import { calendarEn } from './en/calendar';
import { timeEn } from './en/time';
import { campaignsEn } from './en/campaigns';
import { reportsEn } from './en/reports';
import { settingsEn } from './en/settings';
import { workflowsEn } from './en/workflows';
import { preferencesEn } from './en/preferences';
import { publicEn } from './en/public';

// lane: guscio
import { customersEn } from './en/customers';

// lane: oggi
import { todayEn } from './en/today';
import { modulesEn } from './en/modules';
import { setupEn } from './en/setup';

// lane: cronologia
import { phoneEn } from './en/phone';
import { timelineEn } from './en/timeline';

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

export const en = {
  ...commonEn,
  ...shellEn,
  ...authEn,
  ...dashboardEn,
  ...recordsEn,
  ...importEn,
  ...invoicingEn,
  ...calendarEn,
  ...timeEn,
  ...campaignsEn,
  ...reportsEn,
  ...settingsEn,
  ...workflowsEn,
  ...preferencesEn,
  ...publicEn,

  // lane: guscio
  ...customersEn,

  // lane: oggi
  ...todayEn,

  // lane: cronologia
  ...phoneEn,
  ...timelineEn,

  // lane: attivita

  // lane: moduli-avvio
  ...modulesEn,
  ...setupEn,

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
