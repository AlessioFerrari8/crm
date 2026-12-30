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

// Che cosa si può scrivere su un record, nell'ordine in cui si vede
export const COMPOSER_TABS: ComposerTab[] = [
  {
    id: 'note',
    labelKey: 'timeline.tab.note',
    icon: 'pencil',
    when: (ctx) => ctx.canWrite(),
    load: () => import('./forms/note-form').then((m) => m.NoteForm)
  }

  // lane: email
];
