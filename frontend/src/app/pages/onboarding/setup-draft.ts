import { Invoicing, ModuleEdits, Regime } from '../../features/setup/setup.models';

export type Step = 1 | 2 | 3 | 4 | 5;
export type Start = 'customers' | 'sample' | 'empty';

export interface CompanyDraft {
  name: string;
  vatNumber: string;
  city: string;
  regime: Regime | 'unknown';
}

export interface SetupDraft {
  step: Step;
  name: string;
  email: string;
  // null finché non si arriva alla domanda sull'azienda
  company: CompanyDraft | null;
  trade: string | null;
  invoicing: Invoicing | null;
  stock: boolean | null;
  lastInvoice: string;
  edits: ModuleEdits;
  start: Start | null;
}

const KEY = 'setup-draft';
const EMPTY: SetupDraft = {
  step: 1, name: '', email: '', company: null, trade: null, invoicing: null, stock: null, lastInvoice: '', edits: {}, start: null
};

// Le risposte già date, per chi ricarica la pagina o finisce un altro giorno. La password e il codice non ci sono mai
export function readDraft(): SetupDraft {
  try {
    return { ...EMPTY, ...JSON.parse(localStorage.getItem(KEY) ?? '{}') };
  } catch {
    return EMPTY;
  }
}

export function writeDraft(draft: SetupDraft): void {
  localStorage.setItem(KEY, JSON.stringify(draft));
}

export function clearDraft(): void {
  localStorage.removeItem(KEY);
}

// Chi ha già un account riparte dalla seconda domanda. Le risposte di un'altra persona, o di un server rifatto, non valgono
export function draftFor(draft: SetupDraft, email: string): SetupDraft {
  const own = draft.email.trim().toLowerCase() === email.toLowerCase() ? draft : { ...EMPTY, email };
  return own.step === 1 ? { ...own, step: 2 } : own;
}
