import { formatCurrency, optionFor } from '../../core/field-format';
import { labelOf } from '../../core/label';
import { IconName } from '../../core/object-icons';
import { ObjectType } from '../../models/object-type';
import { currentLocale, tr, TranslationKey } from '../../services/i18n';
import { ActivityKind, TimelineItem, TimelineKind, TimelineSummary } from './timeline.models';

export type TimelineFilter = 'all' | 'talks' | 'notes' | 'documents' | 'changes';

// senza elenco il server manda tutto tranne le modifiche ai campi
export const TIMELINE_FILTERS: { id: TimelineFilter; labelKey: TranslationKey; kinds: TimelineKind[] }[] = [
  { id: 'all', labelKey: 'timeline.filter.all', kinds: [] },
  { id: 'talks', labelKey: 'timeline.filter.talks', kinds: ['call', 'meeting', 'chat', 'email', 'event', 'ticket', 'communication'] },
  { id: 'notes', labelKey: 'timeline.filter.notes', kinds: ['note'] },
  {
    id: 'documents',
    labelKey: 'timeline.filter.documents',
    kinds: ['quote', 'sales_order', 'invoice', 'einvoice', 'contract', 'delivery_note', 'visit_report', 'file']
  },
  { id: 'changes', labelKey: 'timeline.filter.changes', kinds: ['change'] }
];

// ── date in parole, nel fuso di chi guarda ──

const DAY_MS = 86_400_000;

// un giorno solo non va letto come mezzanotte UTC
export function parseAt(at: string): Date {
  return new Date(at.length === 10 ? `${at}T00:00:00` : at);
}

// giorni di calendario da `from` a `to`
export function daysBetween(from: Date, to: Date): number {
  const day = (d: Date) => Date.UTC(d.getFullYear(), d.getMonth(), d.getDate());
  return Math.round((day(to) - day(from)) / DAY_MS);
}

export function timeOf(at: string): string {
  return parseAt(at).toLocaleTimeString(currentLocale(), { hour: '2-digit', minute: '2-digit' });
}

// oggi, ieri, domani, poi "lunedì 3 marzo", con l'anno se non è questo
export function dayWords(date: Date, now: Date): string {
  const days = daysBetween(now, date);
  if (Math.abs(days) <= 1) return relative(days, 'day');
  return date.toLocaleDateString(currentLocale(), {
    weekday: 'long', day: 'numeric', month: 'long', year: date.getFullYear() === now.getFullYear() ? undefined : 'numeric'
  });
}

// quanto tempo fa: 12 giorni fa, 3 mesi fa
export function agoWords(date: Date, now: Date): string {
  const days = Math.max(0, daysBetween(date, now));
  if (days < 60) return relative(-days, 'day');
  return days < 365 ? relative(-Math.round(days / 30.4), 'month') : relative(-Math.floor(days / 365), 'year');
}

function relative(n: number, unit: 'day' | 'month' | 'year'): string {
  return new Intl.RelativeTimeFormat(currentLocale(), { numeric: 'auto' }).format(n, unit);
}

// "12 giorni fa, chiamata, Anna"
export function lastContactWords(last: NonNullable<TimelineSummary['lastContact']>, types: ObjectType[] | null, now: Date): string {
  const kind =
    last.kind === 'ticket' || last.kind === 'communication'
      ? labelOf(types?.find((t) => t.key === last.kind)) || last.kind
      : tr(last.kind === 'chat' ? 'timeline.chat.other' : `timeline.kind.${last.kind}`);
  return [agoWords(parseAt(last.at), now), kind.toLocaleLowerCase(currentLocale()), last.author].filter(Boolean).join(', ');
}

// entro quando il prossimo passo: "venerdì", "domani alle 10:00", "in ritardo di 3 giorni"
export function nextStepWhen(next: NonNullable<TimelineSummary['nextStep']>, now: Date): { text: string; late: boolean } | null {
  if (!next.at) return null;
  const at = parseAt(next.at);
  const days = daysBetween(now, at);
  if (days < 0) {
    const howMany = new Intl.NumberFormat(currentLocale(), { style: 'unit', unit: 'day', unitDisplay: 'long' }).format(-days);
    return { text: tr('timeline.late', { days: howMany }), late: true };
  }
  const day = days > 1 && days < 7 ? at.toLocaleDateString(currentLocale(), { weekday: 'long' }) : dayWords(at, now);
  return { text: next.kind === 'event' ? tr('timeline.atTime', { day, time: timeOf(next.at) }) : day, late: false };
}

// con spazi che non vanno a capo
export function minutesWords(minutes: number): string {
  if (minutes < 60) return tr('timeline.minutes', { n: minutes });
  return `${Math.floor(minutes / 60)}h\u00a0${String(minutes % 60).padStart(2, '0')}m`;
}

// ── il flusso ──

export interface TimelineDay {
  key: string;
  label: string;
  items: TimelineItem[];
}

// una riunione che deve ancora cominciare
export function isComing(item: TimelineItem, now: Date): boolean {
  return item.kind === 'event' && Date.parse(item.at) > now.getTime();
}

// Le voci arrivano dalla più recente. Un gruppo per giorno; in cima quello che è in programma, dal più vicino
export function groupByDay(items: TimelineItem[], now: Date): TimelineDay[] {
  const coming = items.filter((i) => isComing(i, now)).sort((a, b) => Date.parse(a.at) - Date.parse(b.at));
  const days = new Map<string, TimelineDay>();
  for (const item of items) {
    if (coming.includes(item)) continue;
    const at = new Date(item.at);
    const key = at.toDateString();
    const day = days.get(key) ?? { key, label: dayWords(at, now), items: [] };
    day.items.push(item);
    days.set(key, day);
  }
  return coming.length > 0 ? [{ key: 'coming', label: tr('timeline.coming'), items: coming }, ...days.values()] : [...days.values()];
}

export interface EntryHead {
  icon: string;
  word: string;
  // dopo il titolo: esito, durata, importo, stato
  details: string[];
  // dove porta il titolo
  link: string[] | null;
}

const KIND_ICONS: Record<ActivityKind, IconName> = { call: 'phone', meeting: 'users', chat: 'message-circle', email: 'mail' };

// che cos'è una voce, a parole. `types` serve a chiamare documenti e stati come li chiama l'azienda
export function entryHead(item: TimelineItem, types: ObjectType[] | null, now: Date): EntryHead {
  switch (item.kind) {
    case 'call':
    case 'meeting':
    case 'chat':
    case 'email':
      return talk(item.kind, item);
    case 'note':
      return head('pencil', tr('timeline.kind.note'));
    case 'file':
      return head('file', tr('timeline.kind.file'));
    case 'change':
      // l'azione arriva già a parole: Creato, Modificato
      return head('clock', item.title ?? '');
    case 'time':
      return head('timer', tr('timeline.kind.time'), [item.durationMin ? minutesWords(item.durationMin) : '']);
    case 'einvoice':
      return head('file-code', tr('timeline.kind.einvoice'), [einvoiceStatus(item.status)]);
    case 'event':
      return {
        ...head('calendar', tr(item.status === 'ended' ? 'timeline.kind.meeting' : 'timeline.kind.planned'), [eventWhen(item, now), minutesOf(item), item.data.location ?? '']),
        link: ['/o', 'calendar_event', item.id]
      };
    case 'communication': {
      const born = record(item, types);
      const kind = item.channel === 'whatsapp' ? 'chat' : item.channel;
      return kind === 'call' || kind === 'meeting' || kind === 'chat' || kind === 'email' ? { ...talk(kind, item), link: born.link } : born;
    }
    default:
      return record(item, types);
  }
}

function head(icon: IconName, word: string, details: string[] = []): EntryHead {
  return { icon, word, details: details.filter(Boolean), link: null };
}

function talk(kind: ActivityKind, item: TimelineItem): EntryHead {
  const word = kind === 'chat' ? chatWord(item) : tr(`timeline.kind.${kind}`);
  const direction = item.direction && kind !== 'meeting' ? tr(`timeline.dir.${kind}.${item.direction}`) : '';
  const outcome = item.outcome && item.outcome !== 'done' ? tr(`timeline.outcome.${item.outcome}`) : '';
  const status = item.status === 'failed' || item.status === 'queued' ? tr(`timeline.status.${item.status}`) : '';
  return head(KIND_ICONS[kind], word, [direction, outcome, minutesOf(item), status]);
}

// un messaggio va o viene; una conversazione incollata ha dentro tutti e due
function chatWord({ channel, direction, kind }: TimelineItem): string {
  if (kind === 'chat' && channel === 'whatsapp' && !direction) return tr('timeline.chat.pasted');
  return tr(channel === 'whatsapp' || channel === 'sms' || channel === 'telegram' ? `timeline.chat.${channel}` : 'timeline.chat.other');
}

function minutesOf(item: TimelineItem): string {
  return item.durationMin ? minutesWords(item.durationMin) : '';
}

// un documento o un'attività da fare: il nome del tipo, l'importo e lo stato di adesso
function record(item: TimelineItem, types: ObjectType[] | null): EntryHead {
  const type = types?.find((t) => t.key === item.kind);
  const states = type?.fields.find((f) => f.type === 'STATUS');
  const status = states && item.status ? labelOf(optionFor(states, item.status)) : '';
  const number = item.data.number && !item.title?.includes(item.data.number) ? item.data.number : '';
  return {
    icon: type?.icon ?? 'file-text',
    word: labelOf(type) || item.kind,
    details: [number, item.data.amount ? formatCurrency(item.data.amount) : '', item.kind === 'ticket' && item.direction === 'in' ? tr('timeline.dir.chat.in') : '', status].filter(Boolean),
    link: ['/o', item.kind, item.id]
  };
}

function einvoiceStatus(status: string | null): string {
  return tr(status === 'sent' ? 'einv.sent' : status === 'ready' || status === 'delivered' || status === 'rejected' || status === 'accepted' ? `einv.status.${status}` : 'einv.status.draft');
}

// di una riunione in programma il giorno non lo dice il gruppo
function eventWhen(item: TimelineItem, now: Date): string {
  if (!isComing(item, now)) return '';
  const day = dayWords(new Date(item.at), now);
  return item.data.allDay ? day : tr('timeline.atTime', { day, time: timeOf(item.at) });
}
