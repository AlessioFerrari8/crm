import { TranslationKey } from '../../services/i18n';
import { TodayBlock, TodayItem } from './today.models';

// ordine della colonna principale; 'upcoming' sta di lato
const MAIN = ['late', 'today', 'appointments', 'outcome', 'waiting', 'recontact'];

export function mainBlocks(blocks: TodayBlock[]): TodayBlock[] {
  return blocks.filter((b) => b.key !== 'upcoming').sort((a, b) => rank(a.key) - rank(b.key));
}

// i blocchi aggiunti più avanti vanno in coda
function rank(key: string): number {
  const i = MAIN.indexOf(key);
  return i < 0 ? MAIN.length : i;
}

// sul telefono i soldi vengono dopo il proprio lavoro e prima di chi aspetta
export function belowMoney(key: string): boolean {
  return rank(key) > MAIN.indexOf('outcome');
}

export interface RowAction {
  label: TranslationKey;
  route: string[];
  query: Record<string, string>;
}

// il pulsante di una riga: la scheda del cliente già pronta a scrivere. Una riunione di cui non si vede il cliente si racconta
// dalla sua scheda
export function rowAction(item: TodayItem, blockKey: string): RowAction | null {
  if (blockKey === 'outcome') {
    const about = item.customer ?? item;
    return { label: 'today.writeOutcome', route: ['/o', about.objectKey, about.id], query: { log: 'meeting', event: item.id } };
  }
  if (blockKey === 'recontact') {
    return { label: 'today.logCall', route: ['/o', item.objectKey, item.id], query: { log: 'call' } };
  }
  return null;
}

export function greetingKey(hour: number): 'today.morning' | 'today.afternoon' | 'today.evening' {
  return hour < 12 ? 'today.morning' : hour < 18 ? 'today.afternoon' : 'today.evening';
}

// una data sola non va letta come mezzanotte UTC
function parse(at: string): Date {
  return new Date(at.length === 10 ? `${at}T00:00:00` : at);
}

export function longDate(date: string, locale: string): string {
  return parse(date).toLocaleDateString(locale, { weekday: 'long', day: 'numeric', month: 'long' });
}

// cosa scrivere a destra della riga: l'ora per le righe di oggi, il giorno per le altre
export function rowWhen(at: string | null, blockKey: string, locale: string, allDay: string): string {
  if (!at) return '';
  const date = parse(at);
  if (Number.isNaN(date.getTime())) return at;
  const time = at.length === 10 ? '' : date.toLocaleTimeString(locale, { hour: '2-digit', minute: '2-digit' });
  if (blockKey === 'today') return time;
  if (blockKey === 'appointments') return time || allDay;
  const day = date.toLocaleDateString(locale, {
    weekday: blockKey === 'upcoming' ? 'short' : undefined,
    day: 'numeric',
    month: 'short'
  });
  return blockKey === 'upcoming' && time ? `${day}, ${time}` : day;
}
