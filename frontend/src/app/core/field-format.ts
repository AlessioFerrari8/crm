// Formattazione dei valori dei campi per la lettura (liste, dettaglio, export).
// La preferenza utente sta in un modulo-level `currentPref` invece che in un service
// iniettabile perché queste funzioni vengono chiamate anche da pipe e template puri, dove non
// c'è un injector a disposizione: UserPreferenceService la spinge qui con setFormatPreference()
// appena la GET torna. Il rovescio della medaglia è che il cambio di preferenza non fa scattare
// il change detection da solo, per questo la pagina preferenze usa previewFormat() con la
// preferenza esplicita invece di leggere currentPref.
import { FieldDef, FieldOption } from '../models/object-type';

import { DEFAULT_PREFERENCE, UserPreference } from '../models/user-preference';
import { currentLocale, tr } from '../services/i18n';
import { toLocalInput } from './date-time';
import { labelOf } from './label';
import { telHref } from './phone-number';
import { readStoredFile } from './stored-file';

let currentPref: UserPreference = DEFAULT_PREFERENCE;

export function setFormatPreference(pref: UserPreference): void {
  currentPref = pref;
}

export interface Chip {
  label: string;
  color?: string;
}

export interface FieldCell {
  kind: 'text' | 'chips' | 'link';
  text: string;
  href?: string;
  chips?: Chip[];
}

export function optionFor(field: FieldDef, value: unknown): FieldOption | undefined {
  return field.options?.find((o) => o.value === value);
}

// rappresentazione testuale semplice (celle di tabella): etichette delle opzioni, valuta/
// percentuali/date formattate; per gli array unisce le etichette
export function formatFieldValue(field: FieldDef, raw: unknown): string {
  if (raw == null || raw === '') return '—';
  if (Array.isArray(raw)) {
    return raw.map((v) => labelOf(optionFor(field, v)) || String(v)).join(', ') || '—';
  }
  if (typeof raw === 'boolean') return raw ? tr('common.yes') : tr('common.no');
  switch (field.type) {
    case 'SELECT':
    case 'STATUS':
      return labelOf(optionFor(field, raw)) || String(raw);
    case 'CURRENCY':
      return formatCurrency(raw);
    case 'PERCENT':
      return `${raw}%`;
    case 'RATING': {
      const n = Number(raw) || 0;
      const max = field.max ?? 5;
      return '★'.repeat(n) + '☆'.repeat(Math.max(0, max - n));
    }
    case 'FILE':
    case 'IMAGE':
      return readStoredFile(raw)?.name ?? String(raw);
    case 'DATE':
      return formatDate(raw, false);
    case 'DATETIME':
    case 'TIMESTAMP':
      return formatDate(raw, true);
    case 'NUMBER':
    case 'DECIMAL':
    case 'FLOAT': return formatNumber(Number(raw), currentPref.currencyDecimals);
    case 'INTEGER':
    case 'BIGINT': return formatNumber(Number(raw), 0);
    // relation: il valore nel jsonb è un UUID (o una lista di UUID se config.multiple). Il titolo non è nel record
    // ma arriva già caricato nel dettaglio o va chiesto
    case 'RELATION': {
      const ids = Array.isArray(raw) ? raw : [raw];
      return ids.map((id) => relationTitle(String(id))).join(', ');
    }
    default:
      return String(raw);
  }
}

// rappresentazione ricca (dettaglio record): badge colorati per le scelte, link cliccabili per
// url/email/telefono, altrimenti testo formattato come sopra
export function fieldCell(field: FieldDef, raw: unknown): FieldCell {
  if (raw == null || raw === '') return { kind: 'text', text: '—' };

  if (field.type === 'SELECT' || field.type === 'STATUS' || field.type === 'MULTISELECT' || field.type === 'TAGS') {
    const values = Array.isArray(raw) ? raw : [raw];
    const chips = values.map((v) => {
      const o = optionFor(field, v);
      return { label: labelOf(o) || String(v), color: o?.color };
    });
    return { kind: 'chips', text: '', chips };
  }
  if (typeof raw === 'string') {
    // COLOR: chip con il colore stesso come sfondo e l'esadecimale come etichetta
    if (field.type === 'COLOR') return { kind: 'chips', text: '', chips: [{ label: raw, color: raw }] };
    const file = field.type === 'FILE' || field.type === 'IMAGE' ? readStoredFile(raw) : null;
    if (file) return { kind: 'link', text: file.name, href: file.href };
    if (field.type === 'URL') return { kind: 'link', text: raw, href: raw };
    if (field.type === 'EMAIL') return { kind: 'link', text: raw, href: `mailto:${raw}` };
    if (field.type === 'PHONE') {
      const href = telHref(raw);
      return href ? { kind: 'link', text: raw, href } : { kind: 'text', text: raw };
    }
  }
  return { kind: 'text', text: formatFieldValue(field, raw) };
}

export function formatCurrency(raw: unknown): string {
  const n = Number(raw);
  if (Number.isNaN(n)) return String(raw);
  return withSymbol(formatNumber(n, currentPref.currencyDecimals));
}

// anteprima con una preferenza ESPLICITA, non quella attiva: serve alla pagina delle
// preferenze, dove l'utente deve vedere l'effetto di una scelta prima di salvarla.
// Sta qui e non nel componente per non avere due copie della stessa formattazione
export function previewFormat(pref: UserPreference, n: number): string {
  return withSymbol(formatNumber(n, pref.currencyDecimals, pref), pref);
}

// un numero come lo scriverebbe l'utente, senza simbolo di valuta
export function formatAmount(n: number, decimals: number = currentPref.currencyDecimals): string {
  return formatNumber(n, decimals);
}

// simbolo dalla valuta preferita, ricavato da Intl invece che da una tabella
// nostra: "EUR" -> "€", "USD" -> "$"; funziona per qualsiasi codice ISO
export function currencySymbol(pref: UserPreference = currentPref): string {
  const parts = new Intl.NumberFormat(currentLocale(), {
    style: 'currency',
    currency: pref.currency,
  }).formatToParts(0);
  return parts.find((p) => p.type === 'currency')?.value ?? pref.currency;
}

function withSymbol(formatted: string, pref: UserPreference = currentPref): string {
  return pref.symbolPlacement === 'BEFORE'
    ? `${currencySymbol(pref)} ${formatted}`
    : `${formatted} ${currencySymbol(pref)}`;
}

// le DATE arrivano come 'YYYY-MM-DD': formattate a mano per evitare lo shift di fuso di new Date()
export function formatDate(raw: unknown, withTime: boolean): string {
  if (typeof raw === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(raw)) return preferredDay(raw);
  const dt = new Date(raw as string);
  if (Number.isNaN(dt.getTime())) return String(raw);
  // un istante, nell'ora di chi guarda e senza i secondi
  const [day, time] = toLocalInput(dt.toISOString()).split('T');
  return withTime ? `${preferredDay(day)} ${time}` : preferredDay(day);
}

function preferredDay(day: string): string {
  const [y, m, d] = day.split('-');
  return currentPref.dateFormat.replace('dd', d).replace('MM', m).replace('yyyy', y);
}


// formattazione a mano e non con toLocaleString: i separatori
// sono scelti dall'utente e possono non corrispondere a nessun locale esistente
function formatNumber(n: number, decimals: number, pref: UserPreference = currentPref): string {
  const fixed = Math.abs(n).toFixed(decimals);
  let [intPart, decPart = ''] = fixed.split('.');

  if (pref.truncateTrailingZeros && decPart) {
    decPart = decPart.replace(/0+$/, '');
  }

  if (pref.groupSeparator) {
    intPart = intPart.replace(/\B(?=(\d{3})+(?!\d))/g, pref.groupSeparator);
  }

  const sign = n < 0 ? '-' : '';
  return decPart ? `${sign}${intPart}${pref.decimalSeparator}${decPart}` : `${sign}${intPart}`;
}


// id -> titolo dei record puntati dai campi relation. la riempie records.service.ts a ogni risposta, si accumula e non
// si svuota mai: è una cache di stringhe corte, e svuoltarla farebbe sfarfallare la lista a ogni cambio pagina
const relationTitles = new Map<string, string>();

export function mergeRelationTitles(titles: Record<string, string> | undefined): void {
  if (!titles) return;
  for (const [id, title] of Object.entries(titles)) {
    if (title) relationTitles.set(id, title);
  }
}

// fallback: le prime otto cifre dell'UUID. Un id accorciato si riconosce come "un id", un id intero sembra un dato
export function relationTitle(id: string): string {
  return relationTitles.get(id) ?? `${id.slice(0, 8)}...`;
}

export function knownTitle(id: string): boolean {
  return relationTitles.has(id);
}
