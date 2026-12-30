import { FieldType } from '../../models/object-type';

export type ActivityKind = 'call' | 'meeting' | 'chat' | 'email';
export type Direction = 'in' | 'out';
export type Channel = 'phone' | 'whatsapp' | 'sms' | 'telegram' | 'video' | 'in_person' | 'email' | 'other';
export type Outcome = 'answered' | 'no_answer' | 'call_back' | 'done';

export interface TimelineFile {
  id: string;
  name: string;
  mime: string | null;
  size: number;
}

// timeline/ActivityDto.java: quello che si manda per creare un'attività o, con i soli campi da cambiare, per modificarla
export interface ActivityDto {
  kind?: ActivityKind;
  direction?: Direction;
  channel?: Channel;
  subject?: string;
  body?: string;
  occurredAt?: string;
  durationMin?: number;
  outcome?: Outcome;
  // solo alla creazione. Il primo è il principale: dà il cliente a nextTask, e le altre schede lo leggono come origine
  recordIds?: string[];
  eventId?: string;
  nextTask?: { title: string; dueDate: string };
}

// timeline/ActivityView.java
export interface ActivityView {
  id: string;
  kind: ActivityKind;
  direction: Direction | null;
  channel: Channel | null;
  subject: string | null;
  body: string | null;
  occurredAt: string;
  durationMin: number | null;
  outcome: Outcome | null;
  status: string;
  source: string;
  authorId: string | null;
  author: string | null;
  eventId: string | null;
  records: { id: string; objectKey: string; title: string; role: string }[];
  files: TimelineFile[];
  createdAt: string;
  updatedAt: string;
  canEdit: boolean;
  nextTaskId: string | null;
}

// i tipi di record che entrano nella cronologia quando nascono
export type BornKind = 'quote' | 'sales_order' | 'invoice' | 'ticket' | 'contract' | 'delivery_note' | 'visit_report' | 'communication';
export type TimelineKind = ActivityKind | BornKind | 'note' | 'file' | 'change' | 'task' | 'event' | 'time' | 'einvoice';

// timeline/TimelineItem.java. `data` porta quello che vale per un tipo solo
export interface TimelineItem {
  id: string;
  kind: TimelineKind;
  at: string;
  direction: Direction | null;
  // le vecchie comunicazioni hanno anche call e meeting
  channel: Channel | 'call' | 'meeting' | null;
  title: string | null;
  text: string | null;
  author: string | null;
  outcome: Outcome | null;
  durationMin: number | null;
  status: string | null;
  // il record collegato da cui arriva; null se è del record aperto
  origin: { id: string; objectKey: string; title: string } | null;
  files: TimelineFile[];
  data: {
    // attività
    eventId?: string | null;
    truncated?: boolean;
    canEdit?: boolean;
    // note
    recordId?: string;
    mine?: boolean;
    updatedAt?: string | null;
    // note e file
    customerVisible?: boolean;
    // modifiche: action è quella del registro, create o update; il titolo è la stessa a parole
    action?: string;
    changes?: { field: string; from: string; to: string }[];
    // documenti
    number?: string | null;
    amount?: number | null;
    // eventi del calendario
    allDay?: boolean;
    location?: string | null;
    // ore
    billable?: boolean;
  };
}

export interface TimelinePage {
  items: TimelineItem[];
  nextCursor: string | null;
}

// timeline/TimelineSummary.java
export interface TimelineSummary {
  lastContact: { at: string; kind: ActivityKind | 'ticket' | 'communication'; direction: Direction | null; author: string | null } | null;
  // `at` è un istante o un giorno solo
  nextStep: { at: string | null; kind: 'task' | 'event' | 'reminder'; title: string; id: string } | null;
}

// timeline/RelatedPanel.java: i record di un tipo che citano quello aperto nel campo `field`
export interface RelatedPanel {
  objectKey: string;
  label: string;
  field: string;
  fieldLabel: string;
  count: number;
  canCreate: boolean;
  columns: { key: string; label: string; type: FieldType }[];
  rows: { id: string; title: string; status: string | null; values: Record<string, unknown> }[];
}
