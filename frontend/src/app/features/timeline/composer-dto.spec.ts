import { ObjectType } from '../../models/object-type';
import { About, callActivity, CallForm, meetingActivity, meetingEvent, MeetingForm, messageActivity, nextHour, nextMorning, pastedActivity, recordIds, relationsOf, taskData } from './composer-dto';
import { parseWhatsapp } from './whatsapp-paste';

const company: About = { objectKey: 'company', id: 'az', title: 'Rossi srl', company: 'az', contact: null };
const quote: About = { objectKey: 'quote', id: 'q1', title: 'PREV-1', company: 'az', contact: 'mario' };
// venerdì 5 marzo 2027, le 16
const now = new Date(2027, 2, 5, 16, 20);
const iso = (day: number, hour: number, minute = 0) => new Date(2027, 2, day, hour, minute).toISOString();

const call: CallForm = { who: null, outcome: 'answered', text: '', minutes: '', when: '', next: '', nextAt: '' };
const meeting: MeetingForm = { who: null, when: '', minutes: '', subject: '', place: '', assignee: null, text: '', next: '', nextAt: '' };

describe('what the composer sends', () => {
  it('puts the record first, unless the person is not its own', () => {
    expect(recordIds(company, '')).toEqual(['az']);
    expect(recordIds(company, 'anna')).toEqual(['anna', 'az']);
    expect(recordIds(quote, 'mario')).toEqual(['q1', 'mario']);
    expect(recordIds(quote, 'anna')).toEqual(['anna', 'q1']);
    expect(recordIds({ ...company, objectKey: 'contact', id: 'anna', contact: 'anna' }, 'anna')).toEqual(['anna']);
  });

  it('sends a call with only what was written: without a date it is now', () => {
    expect(callActivity(call, company, '', now)).toEqual({ kind: 'call', outcome: 'answered', recordIds: ['az'] });
  });

  it('sends the follow-up of a call for the next working morning, or for the chosen time', () => {
    const form = { ...call, text: ' vuole lo sconto ', minutes: '5', when: '2027-03-05T15:00', next: 'inviare preventivo' };
    expect(callActivity(form, company, 'anna', now)).toEqual({
      kind: 'call', outcome: 'answered', recordIds: ['anna', 'az'], body: 'vuole lo sconto', durationMin: 5, occurredAt: iso(5, 15),
      nextTask: { title: 'inviare preventivo', dueDate: iso(8, 9) }
    });
    expect(callActivity({ ...form, nextAt: '2027-03-06T10:30' }, company, '', now).nextTask?.dueDate).toBe(iso(6, 10, 30));
  });

  it('skips the weekend', () => {
    expect(nextMorning(now)).toBe('2027-03-08T09:00');
    expect(nextMorning(new Date(2027, 2, 8, 23))).toBe('2027-03-09T09:00');
  });

  it('ties a task or an event to what the record already says', () => {
    const type = (...keys: string[]) => ({ fields: [{ key: 'title', type: 'TEXT' }, ...keys.map((key) => ({ key, type: 'RELATION' }))] }) as unknown as ObjectType;
    const task = type('company', 'contact', 'project', 'about');
    expect(relationsOf(task, quote)).toEqual({ company: 'az', contact: 'mario', about: 'q1' });
    expect(relationsOf(task, quote, '')).toEqual({ company: 'az', about: 'q1' });
    // chi ha già il suo campo non lo ripete in `about`
    expect(relationsOf(task, company)).toEqual({ company: 'az' });
    const project: About = { objectKey: 'project', id: 'p1', title: 'Impianto', company: null, contact: null };
    expect(relationsOf(task, project)).toEqual({ project: 'p1' });
    expect(relationsOf(type('company', 'contact', 'about'), project)).toEqual({ about: 'p1' });
    // un campo relazione aggiunto dall'utente resta suo
    expect(relationsOf(type('company', 'riferimento'), quote)).toEqual({ company: 'az' });
  });

  it('gives a task to who writes it unless told otherwise', () => {
    expect(taskData({ title: ' Inviare listino ', due: '', assignee: null }, { company: 'az' }, 'me', now)).toEqual({
      title: 'Inviare listino', dueDate: iso(8, 9), assignee: 'me', company: 'az'
    });
    expect(taskData({ title: 'Sopralluogo', due: '2027-03-09T08:00', assignee: 'u2' }, {}, 'me', now)).toEqual({
      title: 'Sopralluogo', dueDate: iso(9, 8), assignee: 'u2'
    });
  });

  it('makes a calendar event of a meeting to come, an hour long if nobody says', () => {
    expect(meetingEvent({ ...meeting, when: nextHour(now), place: 'Trento' }, { company: 'az', contact: 'anna' }, 'Riunione con Anna', 'me')).toEqual({
      title: 'Riunione con Anna', start: iso(5, 17), end: iso(5, 18), location: 'Trento', assignee: 'me', company: 'az', contact: 'anna'
    });
    expect(meetingEvent({ ...meeting, when: '2027-03-09T10:00', minutes: '30', subject: 'Demo', text: 'Prezzi' }, {}, 'x', 'me')).toMatchObject({
      title: 'Demo', start: iso(9, 10), end: iso(9, 10, 30), description: 'Prezzi'
    });
  });

  it('makes an outcome of a meeting that has been', () => {
    const past = { ...meeting, when: '2027-03-04T10:00', minutes: '45', subject: 'Demo', text: 'Piace', next: 'Mandare offerta' };
    expect(meetingActivity(past, quote, 'mario', null, now)).toEqual({
      kind: 'meeting', outcome: 'done', recordIds: ['q1', 'mario'], occurredAt: iso(4, 10), subject: 'Demo', body: 'Piace', durationMin: 45,
      nextTask: { title: 'Mandare offerta', dueDate: iso(8, 9) }
    });
  });

  it('ties the outcome to its calendar event, that already knows customer, title and time', () => {
    expect(meetingActivity({ ...meeting, text: 'Piace' }, quote, 'mario', 'ev1', now)).toEqual({ kind: 'meeting', outcome: 'done', eventId: 'ev1', body: 'Piace' });
  });

  it('sends a message with its channel and direction', () => {
    expect(messageActivity({ who: null, channel: 'whatsapp', direction: 'in', text: ' ok ', when: '' }, quote, 'mario')).toEqual({
      kind: 'chat', channel: 'whatsapp', direction: 'in', body: 'ok', recordIds: ['q1', 'mario']
    });
  });

  it('sends each day of a pasted conversation at the time of its last message', () => {
    const [first, second] = parseWhatsapp('01/03/27, 10:32 - Mario: ciao\n01/03/27, 18:05 - Anna: a domani\n02/03/27, 09:00 - Mario: eccomi');
    expect(pastedActivity(first, company, 'mario')).toEqual({
      kind: 'chat', channel: 'whatsapp', body: '10:32 Mario: ciao\n18:05 Anna: a domani', occurredAt: iso(1, 18, 5), recordIds: ['mario', 'az']
    });
    expect(pastedActivity(second, company, '').occurredAt).toBe(iso(2, 9));
  });
});
