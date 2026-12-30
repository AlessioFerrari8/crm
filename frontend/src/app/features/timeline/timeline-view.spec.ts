import { ObjectType } from '../../models/object-type';
import { I18nService } from '../../services/i18n';
import { TimelineItem } from './timeline.models';
import { agoWords, dayWords, entryHead, groupByDay, lastContactWords, minutesWords, nextStepWhen, parseAt, TIMELINE_FILTERS } from './timeline-view';

const item = (more: Partial<TimelineItem>): TimelineItem => ({
  id: 'i1', kind: 'note', at: '2027-03-03T09:00:00Z', direction: null, channel: null, title: null, text: null, author: 'Anna', outcome: null, durationMin: null, status: null, origin: null, files: [], data: {}, ...more
});
// mezzogiorno del 3 marzo, un mercoledì, nel fuso di chi guarda
const now = new Date(2027, 2, 3, 12, 0);
const at = (day: number, hour = 9, month = 2, year = 2027) => new Date(year, month, day, hour).toISOString();
const i18n = new I18nService();

describe('timeline in words', () => {
  beforeEach(() => i18n.use('it'));

  it('calls the days by name, with the year only when it is another one', () => {
    expect(dayWords(new Date(2027, 2, 3, 23, 59), now)).toBe('oggi');
    expect(dayWords(new Date(2027, 2, 2, 0, 1), now)).toBe('ieri');
    expect(dayWords(new Date(2027, 2, 4), now)).toBe('domani');
    expect(dayWords(new Date(2027, 2, 1), now)).toBe('lunedì 1 marzo');
    expect(dayWords(new Date(2026, 11, 29), now)).toBe('martedì 29 dicembre 2026');
    i18n.use('en');
    expect(dayWords(new Date(2027, 2, 2), now)).toBe('yesterday');
    expect(dayWords(new Date(2027, 2, 1), now).replace(',', '')).toBe('Monday 1 March');
  });

  it('counts calendar days, not hours', () => {
    // ieri alle 23 sono 13 ore, ma è ieri
    expect(agoWords(new Date(2027, 2, 2, 23), now)).toBe('ieri');
    expect(agoWords(new Date(2027, 2, 3, 0, 5), now)).toBe('oggi');
    expect(agoWords(new Date(2027, 1, 19), now)).toBe('12 giorni fa');
    expect(agoWords(new Date(2026, 11, 3), now)).toBe('3 mesi fa');
    expect(agoWords(new Date(2025, 1, 1), now)).toBe('2 anni fa');
    // l'orologio del server un po' avanti
    expect(agoWords(new Date(2027, 2, 4), now)).toBe('oggi');
  });

  it('reads a day without a time as that day, whatever the time zone', () => {
    expect(parseAt('2027-03-04').getDate()).toBe(4);
  });

  it('writes the minutes like the hours of a record', () => {
    expect([minutesWords(5), minutesWords(60), minutesWords(95)]).toEqual(['5\u00a0min', '1h\u00a000m', '1h\u00a035m']);
  });
});

describe('the two lines under the title', () => {
  const next = (when: string | null, kind: 'task' | 'event' = 'task') => nextStepWhen({ at: when, kind, title: 'x', id: 'x' }, now);
  beforeEach(() => i18n.use('it'));

  it('say when, how and who was the last contact', () => {
    expect(lastContactWords({ at: new Date(2027, 1, 19).toISOString(), kind: 'call', direction: 'out', author: 'Anna' }, null, now)).toBe('12 giorni fa, chiamata, Anna');
    // un messaggio del cliente non ha un autore fra noi
    expect(lastContactWords({ at: at(2), kind: 'chat', direction: 'in', author: null }, null, now)).toBe('ieri, messaggio');
    const types = [{ key: 'ticket', label: 'Richiesta' }] as unknown as ObjectType[];
    expect(lastContactWords({ at: at(3), kind: 'ticket', direction: 'in', author: null }, types, now)).toBe('oggi, richiesta');
  });

  it('say by when the next step is due, or how late it is', () => {
    expect(next(at(3, 18))).toEqual({ text: 'oggi', late: false });
    expect(next(at(4))).toEqual({ text: 'domani', late: false });
    expect(next(at(5))).toEqual({ text: 'venerdì', late: false });
    // fra una settimana il solo nome del giorno sarebbe un altro giorno
    expect(next(at(10))).toEqual({ text: 'mercoledì 10 marzo', late: false });
    expect(next('2027-03-05')).toEqual({ text: 'venerdì', late: false });
    expect(next(at(4, 10), 'event')).toEqual({ text: 'domani alle 10:00', late: false });
    expect(next(at(2))).toEqual({ text: 'in ritardo di 1 giorno', late: true });
    expect(next(at(1))).toEqual({ text: 'in ritardo di 2 giorni', late: true });
    expect(next(null)).toBeNull();
    i18n.use('en');
    expect(next(at(1))?.text).toBe('2 days late');
  });
});

describe('timeline by day', () => {
  beforeEach(() => i18n.use('it'));

  it('makes a group for each day, keeping the order it gets', () => {
    const days = groupByDay([item({ id: 'a', at: at(3, 11) }), item({ id: 'b', at: at(3, 8) }), item({ id: 'c', at: at(1) })], now);
    expect(days.map((d) => [d.label, d.items.map((i) => i.id)])).toEqual([['oggi', ['a', 'b']], ['lunedì 1 marzo', ['c']]]);
  });

  it('puts what is still to come on top, the nearest first, and an event of this morning under today', () => {
    const event = (id: string, when: string) => item({ id, kind: 'event', at: when, status: 'planned' });
    const days = groupByDay([event('far', at(20)), event('near', at(4)), item({ id: 'n', at: at(3, 11) }), event('morning', at(3, 8))], now);
    expect(days.map((d) => [d.label, d.items.map((i) => i.id)])).toEqual([['In programma', ['near', 'far']], ['oggi', ['n', 'morning']]]);
  });
});

describe('what an entry is', () => {
  const types = [
    { key: 'quote', label: 'Preventivo', icon: 'file-text', fields: [{ key: 'status', type: 'STATUS', options: [{ value: 'sent', label: 'Inviato' }] }] },
    { key: 'communication', label: 'Comunicazione', icon: 'mail', fields: [] }
  ] as unknown as ObjectType[];
  const read = (more: Partial<TimelineItem>) => {
    const { word, details } = entryHead(item(more), types, now);
    return [word, ...details].join(' · ');
  };
  beforeEach(() => i18n.use('it'));

  it('says direction, outcome and length of a conversation', () => {
    expect(read({ kind: 'call', outcome: 'no_answer', status: 'done' })).toBe('Chiamata · Non risponde');
    expect(read({ kind: 'call', direction: 'in', outcome: 'answered', durationMin: 5 })).toBe('Chiamata · ricevuta · Risposto · 5\u00a0min');
    expect(read({ kind: 'chat', channel: 'whatsapp', direction: 'out' })).toBe('Messaggio WhatsApp · inviato');
    expect(read({ kind: 'chat', channel: 'other' })).toBe('Messaggio');
    // incollata: ha dentro quello che si è scritto e quello che si è ricevuto
    expect(read({ kind: 'chat', channel: 'whatsapp' })).toBe('Conversazione WhatsApp');
    // una riunione fatta non ha bisogno di dirlo
    expect(read({ kind: 'meeting', outcome: 'done', durationMin: 60 })).toBe('Riunione · 1h\u00a000m');
    expect(read({ kind: 'email', direction: 'out', status: 'failed' })).toBe('Email · inviata · non inviata');
  });

  it('calls documents and their state as the company does, with a link', () => {
    const quote = item({ id: 'q1', kind: 'quote', title: 'PREV-1', status: 'sent', data: { number: 'PREV-1', amount: 1200 } });
    expect(entryHead(quote, types, now)).toMatchObject({ word: 'Preventivo', icon: 'file-text', link: ['/o', 'quote', 'q1'], details: ['1.200,00 €', 'Inviato'] });
    // un numero che non è già nel titolo si legge
    expect(entryHead({ ...quote, title: 'Impianto' }, types, now).details[0]).toBe('PREV-1');
  });

  it('reads the old communications as calls, meetings and messages', () => {
    expect(read({ kind: 'communication', channel: 'whatsapp' })).toBe('Messaggio WhatsApp');
    expect(entryHead(item({ id: 'c1', kind: 'communication', channel: 'call' }), types, now)).toMatchObject({ word: 'Chiamata', icon: 'phone', link: ['/o', 'communication', 'c1'] });
    expect(read({ kind: 'communication' })).toBe('Comunicazione');
  });

  it('tells a meeting still to come from one that has ended', () => {
    const when = at(4, 10);
    expect(read({ kind: 'event', at: when, status: 'planned', durationMin: 45, data: { location: 'Trento' } })).toBe('Riunione in programma · domani alle 10:00 · 45\u00a0min · Trento');
    expect(read({ kind: 'event', at: at(5), status: 'planned', data: { allDay: true } })).toBe('Riunione in programma · venerdì 5 marzo');
    expect(read({ kind: 'event', at: at(1), status: 'ended' })).toBe('Riunione');
  });

  it('keeps field changes out of every filter but theirs', () => {
    const kinds = Object.fromEntries(TIMELINE_FILTERS.map((f) => [f.id, f.kinds]));
    expect(kinds['all']).toEqual([]);
    expect(TIMELINE_FILTERS.filter((f) => f.kinds.includes('change')).map((f) => f.id)).toEqual(['changes']);
  });
});
