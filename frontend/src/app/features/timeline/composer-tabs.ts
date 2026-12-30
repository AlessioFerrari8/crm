import { InputSignal, Type } from '@angular/core';

import { IconName } from '../../core/object-icons';
import { RecordContext } from '../../core/record-context';
import { TranslationKey } from '../../services/i18n';

// Il modulo di una scheda: un <form> con dentro app-composer-footer. Bozza e chiusura le dà ComposerState
export interface ComposerForm {
  readonly ctx: InputSignal<RecordContext>;
}

export interface ComposerTab {
  id: string;
  labelKey: TranslationKey;
  icon: IconName;
  // letto dentro un computed: può usare i signal del contesto
  when(ctx: RecordContext): boolean;
  load(): Promise<Type<ComposerForm>>;
}

// lasciare qualcosa da fare: la scheda Attività, e "E poi?" nelle altre
export function canPlan(ctx: RecordContext): boolean {
  return ctx.moduleOn('tasks') && ctx.canWrite('task');
}

// un cliente da seguire. Un'attività o un evento sono già un passo, non ne hanno uno dopo
export function canFollow(ctx: RecordContext): boolean {
  return canPlan(ctx) && hasCustomer(ctx) && !['task', 'calendar_event', 'reminder'].includes(ctx.objectKey());
}

function canTalk(ctx: RecordContext, channel: string): boolean {
  return hasCustomer(ctx) && ctx.canWrite('activity') && ctx.moduleOn(channel);
}

// l'azienda, una persona, o un record che ne ha uno
function hasCustomer(ctx: RecordContext): boolean {
  const customer = ['company', 'contact'];
  return customer.includes(ctx.objectKey()) || !!ctx.type()?.fields.some((f) => f.type === 'RELATION' && customer.includes(f.key));
}

// Che cosa si può scrivere su un record, nell'ordine in cui si vede
export const COMPOSER_TABS: ComposerTab[] = [
  {
    id: 'note',
    labelKey: 'timeline.kind.note',
    icon: 'pencil',
    when: (ctx) => ctx.canWrite(),
    load: () => import('./forms/note-form').then((m) => m.NoteForm)
  },
  {
    id: 'call',
    labelKey: 'timeline.kind.call',
    icon: 'phone',
    when: (ctx) => canTalk(ctx, 'channel_phone'),
    load: () => import('./forms/call-form').then((m) => m.CallForm)
  },
  {
    id: 'meeting',
    labelKey: 'timeline.kind.meeting',
    icon: 'users',
    when: (ctx) => canTalk(ctx, 'channel_meetings'),
    load: () => import('./forms/meeting-form').then((m) => m.MeetingForm)
  },
  {
    id: 'message',
    labelKey: 'timeline.chat.other',
    icon: 'message-circle',
    when: (ctx) => canTalk(ctx, 'channel_whatsapp'),
    load: () => import('./forms/message-form').then((m) => m.MessageForm)
  },
  {
    id: 'task',
    labelKey: 'timeline.tab.task',
    icon: 'check-square',
    when: canPlan,
    load: () => import('./forms/task-form').then((m) => m.TaskForm)
  }

  // lane: email
];
