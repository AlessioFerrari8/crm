import { TodayBlock } from './today.models';

// ordine della colonna principale; 'upcoming' sta di lato
const MAIN = ['late', 'today', 'appointments', 'waiting'];

export function mainBlocks(blocks: TodayBlock[]): TodayBlock[] {
  return blocks.filter((b) => b.key !== 'upcoming').sort((a, b) => rank(a.key) - rank(b.key));
}

// i blocchi aggiunti più avanti vanno in coda
function rank(key: string): number {
  const i = MAIN.indexOf(key);
  return i < 0 ? MAIN.length : i;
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
