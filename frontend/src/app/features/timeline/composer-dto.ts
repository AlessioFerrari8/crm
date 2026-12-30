import { fromLocalInput, toLocalInput } from '../../core/date-time';
import { RecordContext } from '../../core/record-context';
import { ObjectType } from '../../models/object-type';
import { ActivityDto, Channel, Direction, Outcome } from './timeline.models';
import { PastedDay } from './whatsapp-paste';

// Dai campi di una scheda del compositore a quello che si manda al server

// il record su cui si scrive, e il suo cliente
export interface About {
  objectKey: string;
  id: string;
  title: string;
  company: string | null;
  contact: string | null;
}

export function aboutOf(ctx: RecordContext): About {
  const objectKey = ctx.objectKey();
  const customer = (type: string) => {
    if (objectKey === type) return ctx.recordId();
    const id = ctx.record()?.data[type];
    return typeof id === 'string' && id ? id : null;
  };
  return { objectKey, id: ctx.recordId(), title: ctx.record()?.title ?? '', company: customer('company'), contact: customer('contact') };
}

// I campi relazione di un tipo che da qui si sanno già: il cliente e il record stesso. Una richiesta o un preventivo non hanno
// un campo loro: vanno in `about`, che è nascosto
export function relationsOf(type: ObjectType | undefined, about: About, person = about.contact): Record<string, string> {
  const relations = (type?.fields ?? []).filter((f) => f.type === 'RELATION').map((f) => f.key);
  const own = relations.includes(about.objectKey) ? about.objectKey : 'about';
  const known: Record<string, string | null> = { company: about.company, contact: person, [own]: about.id };
  return Object.fromEntries(relations.map((key) => [key, known[key]]).filter(([, id]) => id));
}

// Il primo è il principale: dà il cliente all'attività che segue, ed è l'origine che si legge sulle altre schede. Una persona
// che non è già quella del record viene prima, o l'attività andrebbe a un'altra
export function recordIds(about: About, person: string): string[] {
  if (!person || person === about.id) return [about.id];
  return person === about.contact ? [about.id, person] : [person, about.id];
}

// "E poi?": che cosa c'è da fare dopo, ed entro quando. Senza una data vale il mattino dopo
export interface NextStep {
  next: string;
  nextAt: string;
}

// le 9 di domani, o di lunedì. Come lo vuole un campo datetime-local
export function nextMorning(now: Date): string {
  const day = new Date(now.getFullYear(), now.getMonth(), now.getDate() + 1, 9);
  while (day.getDay() === 0 || day.getDay() === 6) day.setDate(day.getDate() + 1);
  return toLocalInput(day.toISOString());
}

function nextTask(form: NextStep, now: Date): Pick<ActivityDto, 'nextTask'> {
  const title = form.next.trim();
  return title ? { nextTask: { title, dueDate: fromLocalInput(form.nextAt || nextMorning(now)) } } : {};
}

// un campo lasciato vuoto non si manda
function optional<K extends string, V>(key: K, value: V | '' | null | undefined): { [P in K]?: V } {
  return (value ? { [key]: value } : {}) as { [P in K]?: V };
}

export interface CallForm extends NextStep {
  // null: chi viene proposto
  who: string | null;
  outcome: Outcome;
  text: string;
  minutes: string;
  // vuoto: adesso
  when: string;
}

export function callActivity(form: CallForm, about: About, person: string, now: Date): ActivityDto {
  return {
    kind: 'call',
    outcome: form.outcome,
    recordIds: recordIds(about, person),
    ...optional('body', form.text.trim()),
    ...optional('durationMin', Number(form.minutes)),
    ...optional('occurredAt', fromLocalInput(form.when)),
    ...nextTask(form, now)
  };
}

export interface TaskForm {
  title: string;
  // vuoto: il mattino dopo
  due: string;
  // null: chi scrive
  assignee: string | null;
}

export function taskData(form: TaskForm, relations: Record<string, string>, me: string | null, now: Date): Record<string, unknown> {
  return { ...relations, title: form.title.trim(), dueDate: fromLocalInput(form.due || nextMorning(now)), ...optional('assignee', form.assignee ?? me) };
}

export interface MeetingForm extends NextStep {
  who: string | null;
  when: string;
  minutes: string;
  subject: string;
  place: string;
  assignee: string | null;
  // di che cosa si parlerà, o com'è andata
  text: string;
}

// la prossima ora piena
export function nextHour(now: Date): string {
  return toLocalInput(new Date(now.getFullYear(), now.getMonth(), now.getDate(), now.getHours() + 1).toISOString());
}

// una riunione che deve ancora esserci è un evento del calendario
export function meetingEvent(form: MeetingForm, relations: Record<string, string>, title: string, me: string | null): Record<string, unknown> {
  const start = fromLocalInput(form.when);
  const minutes = Number(form.minutes) || 60;
  return {
    ...relations,
    title: form.subject.trim() || title,
    start,
    end: new Date(Date.parse(start) + minutes * 60_000).toISOString(),
    ...optional('location', form.place.trim()),
    ...optional('description', form.text.trim()),
    ...optional('assignee', form.assignee ?? me)
  };
}

// una che c'è già stata. Con l'evento del calendario, cliente, titolo e ora li mette il server da quello
export function meetingActivity(form: MeetingForm, about: About, person: string, event: string | null, now: Date): ActivityDto {
  return {
    kind: 'meeting',
    outcome: 'done',
    ...(event
      ? { eventId: event }
      : { recordIds: recordIds(about, person), occurredAt: fromLocalInput(form.when), ...optional('subject', form.subject.trim()) }),
    ...optional('body', form.text.trim()),
    ...optional('durationMin', Number(form.minutes)),
    ...nextTask(form, now)
  };
}

export interface MessageForm {
  who: string | null;
  channel: Channel;
  direction: Direction;
  text: string;
  when: string;
}

export function messageActivity(form: MessageForm, about: About, person: string): ActivityDto {
  return {
    kind: 'chat',
    channel: form.channel,
    direction: form.direction,
    body: form.text.trim(),
    recordIds: recordIds(about, person),
    ...optional('occurredAt', fromLocalInput(form.when))
  };
}

// un giorno di una conversazione incollata, con l'ora dell'ultimo messaggio
export function pastedActivity(day: PastedDay, about: About, person: string): ActivityDto {
  return { kind: 'chat', channel: 'whatsapp', body: day.text, occurredAt: day.lastAt.toISOString(), recordIds: recordIds(about, person) };
}
