import { ObjectType } from '../models/object-type';
import { TranslationKey } from '../services/i18n';
import { IconName } from './object-icons';

// quello che il pulsante "+ Nuovo" mette a disposizione delle sue voci
export interface QuickCreateContext {
  // il tipo, se è acceso e chi guarda può crearne; altrimenti null
  type(key: string): ObjectType | null;
  // apre il modulo breve: una voce di QUICK_FORMS, o la chiave di un tipo
  openForm(form: string): void;
}

export interface QuickCreateEntry {
  id: string;
  // nome della voce. Con `type` si usa invece il nome del tipo, che nelle impostazioni si può cambiare
  labelKey?: TranslationKey;
  type?: string;
  icon: IconName;
  // letto dentro un computed
  when(ctx: QuickCreateContext): boolean;
  // Può chiamare inject()
  open(ctx: QuickCreateContext): void;
}

// I campi che contano quando si crea in fretta. Gli altri si aprono con "Tutti i campi"
export interface QuickForm {
  type: string;
  titleKey: TranslationKey;
  fields: string[];
  // valori fissi
  preset?: Record<string, unknown>;
  // la data che comincia da oggi, anche se nel modulo breve non si vede
  today?: string;
  // chiede il cliente, azienda o privato
  customer?: boolean;
  // chiede una nota, che finisce fra le note del record
  note?: boolean;
}

export const QUICK_FORMS: Record<string, QuickForm> = {
  company: { type: 'company', titleKey: 'quick.newCompany', fields: ['name', 'vat', 'phone', 'email', 'city'] },
  private: { type: 'contact', titleKey: 'quick.newPrivate', fields: ['firstName', 'lastName', 'phone', 'email', 'city'], preset: { type: 'private' }, note: true },
  contact: { type: 'contact', titleKey: 'quick.newContact', fields: ['firstName', 'lastName', 'company', 'role', 'phone', 'email'], preset: { type: 'company' } },
  quote: { type: 'quote', titleKey: 'quick.newQuote', fields: ['subject', 'validUntil'], today: 'quoteDate', customer: true },
  invoice: { type: 'invoice', titleKey: 'quick.newInvoice', fields: ['issueDate', 'dueDate'], today: 'issueDate', customer: true },
  task: { type: 'task', titleKey: 'quick.newTask', fields: ['title', 'dueDate', 'assignee'], customer: true },
  calendar_event: { type: 'calendar_event', titleKey: 'quick.newEvent', fields: ['title', 'start', 'end', 'location'], customer: true }
};

// voce che apre un modulo breve
function form(id: string, labelKey: TranslationKey, icon: IconName): QuickCreateEntry {
  return { id, labelKey, icon, when: (ctx) => ctx.type(QUICK_FORMS[id].type) !== null, open: (ctx) => ctx.openForm(id) };
}

// Le voci del pulsante "+ Nuovo", nell'ordine in cui si vedono. Gli altri tipi stanno sotto "Altro tipo..."
export const QUICK_CREATE: QuickCreateEntry[] = [
  {
    // azienda o privato lo chiede la finestra
    id: 'customer',
    labelKey: 'quick.customer',
    icon: 'users',
    when: (ctx) => ctx.type('company') !== null || ctx.type('contact') !== null,
    open: (ctx) => ctx.openForm('customer')
  },
  form('contact', 'quick.contact', 'user'),
  form('quote', 'quick.quote', 'file-text'),
  form('invoice', 'quick.invoice', 'receipt'),
  form('task', 'quick.task', 'check-square'),
  form('calendar_event', 'quick.event', 'calendar'),

  // lane: guscio

  // lane: oggi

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
];
