import { ObjectType } from '../models/object-type';
import { TranslationKey } from '../services/i18n';
import { IconName } from './object-icons';

// quello che il pulsante "+" mette a disposizione delle sue voci
export interface QuickCreateContext {
  // il tipo, se è acceso e chi guarda può crearne; altrimenti null
  type(key: string): ObjectType | null;
  // mostra nella finestra i campi obbligatori di quel tipo
  openForm(key: string): void;
}

export interface QuickCreateEntry {
  id: string;
  // nome della voce. Con `type` si usa invece il nome del tipo, che nelle impostazioni si può cambiare
  labelKey?: TranslationKey;
  type?: string;
  icon: IconName;
  shortcut?: string;
  // letto dentro un computed
  when(ctx: QuickCreateContext): boolean;
  // Può chiamare inject(). Se non usa openForm la finestra si chiude
  open(ctx: QuickCreateContext): void;
}

// voce che apre i campi obbligatori di un tipo
function form(key: string, icon: IconName): QuickCreateEntry {
  return { id: key, type: key, icon, when: (ctx) => ctx.type(key) !== null, open: (ctx) => ctx.openForm(key) };
}

// Le voci del pulsante "+", nell'ordine in cui si vedono
export const QUICK_CREATE: QuickCreateEntry[] = [
  form('lead', 'filter'),
  form('company', 'building'),
  form('ticket', 'life-buoy'),
  form('calendar_event', 'calendar'),
  form('contact', 'user'),
  form('opportunity', 'trending-up'),
  form('project', 'folder-kanban'),
  form('task', 'check-square'),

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
