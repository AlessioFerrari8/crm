import { computed, inject, Signal } from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { catchError, map, of, switchMap } from 'rxjs';

import { relationTitle } from '../../../core/field-format';
import { RecordContext } from '../../../core/record-context';
import { RecordsService } from '../../../services/records.service';
import { aboutOf } from '../composer-dto';

export interface Person {
  id: string;
  title: string;
}

// Con chi si può aver parlato su un record: il suo contatto e quelli della sua azienda. `usual` è chi viene proposto: il
// contatto del record, o l'unico dell'azienda. Da chiamare dove si può usare inject()
export function peopleOf(ctx: Signal<RecordContext>): { list: Signal<Person[]>; usual: Signal<string> } {
  const records = inject(RecordsService);
  const about = computed(() => aboutOf(ctx()));
  // sulla scheda di una persona si parla con lei: niente da scegliere
  const company = computed(() => (about().objectKey === 'contact' || !ctx().canRead('contact') ? null : about().company));
  const colleagues = toSignal(
    toObservable(company).pipe(
      switchMap((id) =>
        id
          ? records.queryAdvanced('contact', { pageSize: 100, filter: { combinator: 'and', conditions: [{ field: 'company', op: 'eq', value: id }] } }).pipe(
              map((r) => r.items),
              catchError(() => of([]))
            )
          : of([])
      )
    ),
    { initialValue: [] }
  );
  const list = computed<Person[]>(() => {
    const { objectKey, contact } = about();
    if (objectKey === 'contact') return [];
    const own = contact && !colleagues().some((p) => p.id === contact) ? [{ id: contact, title: relationTitle(contact) }] : [];
    return [...own, ...colleagues()];
  });
  const usual = computed(() => about().contact ?? (about().objectKey === 'company' && list().length === 1 ? list()[0].id : ''));
  return { list, usual };
}
