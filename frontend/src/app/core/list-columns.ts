import { Injector, runInInjectionContext } from '@angular/core';
import { catchError, forkJoin, map, Observable, of } from 'rxjs';

import { TranslationKey } from '../services/i18n';

export interface ColumnCell {
  text: string;
  tone?: 'success' | 'warning' | 'error' | 'muted';
}

// Una colonna calcolata: non è un campo del record, il valore arriva a parte
export interface ListColumn {
  // chiave del tipo
  type: string;
  key: string;
  labelKey: TranslationKey;
  // una sola chiamata con gli id della pagina in vista. Può chiamare inject()
  load(ids: string[]): Observable<Record<string, ColumnCell>>;
}

// per chiave di colonna, poi per id di record
export type ColumnValues = Record<string, Record<string, ColumnCell>>;

// Le colonne calcolate, mostrate dopo quelle normali nell'ordine in cui stanno qui
export const LIST_COLUMNS: ListColumn[] = [
  // lane: guscio

  // lane: oggi

  // lane: cronologia

  // lane: attivita

  // lane: moduli-avvio

  // lane: documenti

  // lane: email

  // lane: importa

  // lane: fatture

  // lane: lista

  // lane: trattative

  // lane: incassi

  // lane: costruttore

  // lane: calendario

  // lane: contabilita

  // lane: acquisti-magazzino

  // lane: automazioni

  // lane: ricorrenze

  // lane: carddav

  // lane: lingue

  // lane: pacchetti

  // lane: registro-demo

  // lane: notifiche-push
];

// una colonna che non risponde resta vuota, le altre si vedono lo stesso
export function loadColumns(columns: ListColumn[], ids: string[], injector: Injector): Observable<ColumnValues> {
  if (columns.length === 0 || ids.length === 0) return of({});
  const calls = columns.map((c) =>
    runInInjectionContext(injector, () => c.load(ids)).pipe(
      catchError(() => of({})),
      map((values) => [c.key, values] as const)
    )
  );
  return forkJoin(calls).pipe(map((pairs) => Object.fromEntries(pairs)));
}
