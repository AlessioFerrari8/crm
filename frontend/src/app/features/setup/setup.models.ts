import { AppModule, dependents } from '../modules/modules.models';

export type Invoicing = 'yes' | 'no' | 'later';
export type Regime = 'RF01' | 'RF19';

// quello che manca non è ancora stato chiesto
export interface SetupAnswers {
  company?: { name: string; vatNumber: string; city: string; fiscalRegime: Regime };
  trade?: string;
  invoicing?: Invoicing;
  stock?: boolean;
  // i moduli scelti a mano; senza, valgono quelli proposti
  modules?: string[];
  lastInvoice?: number;
  names?: boolean;
  // i tipi da rinominare fra quelli del mestiere; senza, tutti
  renameTypes?: string[];
  sample?: boolean;
}

export interface Trade {
  key: string;
  name: string;
}

export interface Numbering {
  lastUsed: number | null;
  next: number;
  example: string;
}

export interface SetupStatus {
  done: boolean;
  trade: string | null;
  company: { name: string; vatNumber: string | null; city: string | null; fiscalRegime: string | null };
  trades: Trade[];
  sampleData: boolean;
  invoiceNumbering: Numbering;
}

export interface TypeNames {
  one: string;
  many: string;
}

export interface SetupProposal {
  modules: AppModule[];
  on: string[];
  // custom: il nome di adesso non è quello di serie del tipo, l'ha scelto l'utente
  names: { type: string; before: TypeNames; after: TypeNames; custom: boolean }[];
  // bollo, ritenuta e cassa non sono gestiti, e a questo lavoro servono
  withoutInvoices: boolean;
}

export interface Simplified {
  undoToken: string;
  undoExpiresAt: string;
}

// i moduli cambiati a mano rispetto alla proposta
export type ModuleEdits = Record<string, boolean>;

// Accendere porta con sé i moduli che servono, spegnere quelli che senza non funzionano
export function toggled(on: ReadonlySet<string>, key: string, modules: AppModule[]): Set<string> {
  const next = new Set(on);
  if (on.has(key)) {
    next.delete(key);
    for (const m of dependents(key, modules.map((m) => ({ ...m, enabled: on.has(m.key) })))) next.delete(m.key);
    return next;
  }
  const add = (k: string) => {
    next.add(k);
    modules.find((m) => m.key === k)?.requires.filter((r) => !next.has(r)).forEach(add);
  };
  add(key);
  return next;
}

export function editsOf(proposal: SetupProposal, on: ReadonlySet<string>): ModuleEdits {
  return Object.fromEntries(proposal.modules.filter((m) => proposal.on.includes(m.key) !== on.has(m.key)).map((m) => [m.key, on.has(m.key)]));
}

// Le scelte fatte a mano restano anche quando un'altra risposta cambia la proposta
export function withEdits(proposal: SetupProposal, edits: ModuleEdits): Set<string> {
  return Object.entries(edits)
    .filter(([key]) => proposal.modules.some((m) => m.key === key))
    .sort(([, a], [, b]) => Number(a) - Number(b))
    .reduce<Set<string>>((on, [key, wanted]) => (on.has(key) === wanted ? on : toggled(on, key, proposal.modules)), new Set(proposal.on));
}

// "IT" più undici cifre con quella di controllo giusta, o null: le stesse regole del server
export function normalizeVat(raw: string): string | null {
  const digits = raw.replace(/[\s.]/g, '').toUpperCase().replace(/^IT/, '');
  if (!/^\d{11}$/.test(digits) || /^0+$/.test(digits)) return null;
  const sum = [...digits].map(Number).reduce((total, d, i) => total + (i % 2 === 0 ? d : d > 4 ? d * 2 - 9 : d * 2), 0);
  return sum % 10 === 0 ? `IT${digits}` : null;
}

export const LAST_INVOICE_MAX = 999_998;

// vuoto = nessuna fattura quest'anno (null); undefined se non è un numero accettato
export function parseLastInvoice(raw: string): number | null | undefined {
  const text = raw.trim();
  if (!text) return null;
  return /^\d+$/.test(text) && Number(text) <= LAST_INVOICE_MAX ? Number(text) : undefined;
}

// "FT2026-0001" con l'ultima fattura 41 diventa "FT2026-0042". Se l'anno è attaccato al numero resta com'è
export function invoiceNumber(example: string, last: number, year: number): string {
  const tail = /\d+$/.exec(example)?.[0] ?? '';
  const counter = tail.length > 4 && tail.startsWith(String(year)) ? tail.slice(4) : tail;
  return example.slice(0, example.length - counter.length) + String(last + 1).padStart(counter.length, '0');
}
