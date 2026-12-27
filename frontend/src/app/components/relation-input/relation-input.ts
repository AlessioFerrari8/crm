import { Component, computed, DestroyRef, inject, input, model, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { catchError, debounceTime, distinctUntilChanged, map, of, switchMap, tap } from 'rxjs';

import { knownTitle, relationTitle } from '../../core/field-format';
import { labelOf } from '../../core/label';
import { FieldDef } from '../../models/object-type';
import { RecordItem } from '../../models/record';
import { RecordsService } from '../../services/records.service';
import { I18nService } from '../../services/i18n';
import { QuickCreateService } from '../../services/quick-create.service';

// Picker di record collegati per i campi RELATION/LOOKUP. Cerca nell'ObjectType target
// (config.targetObject) con debounce. config.multiple decide singolo vs multiplo - il valore nel
// form e' un id (string) o una lista di id (string[]), come si aspetta RecordValidator lato backend.
@Component({
  selector: 'app-relation-input',
  standalone: true,
  imports: [ReactiveFormsModule],
  templateUrl: './relation-input.html'
})
export class RelationInput implements OnInit {
  protected readonly labelOf = labelOf;
  protected readonly i18n = inject(I18nService);
  private readonly recordsService = inject(RecordsService);
  private readonly quick = inject(QuickCreateService);
  private readonly destroyRef = inject(DestroyRef);

  readonly field = input.required<FieldDef>();
  // value: string (singolo) | string[] (multiplo)
  readonly value = model<string | string[] | null>(null);

  protected readonly search = new FormControl('', { nonNullable: true });
  // testo a cui si riferiscono i risultati; vuoto: elenco chiuso
  protected readonly term = signal('');

  protected readonly targetKey = computed(() => (this.field().config?.['targetObject'] as string) ?? '');
  protected readonly multiple = computed(() => this.field().config?.['multiple'] === true);
  protected readonly canCreate = computed(() => this.quick.canOpen(this.targetKey()));

  // titoli dei record scelti, per id
  private readonly titles = signal<Record<string, string>>({});
  protected readonly selected = computed(() =>
    [this.value() ?? []].flat().filter(Boolean).map((id) => ({ id, title: this.titles()[id] ?? relationTitle(id) }))
  );

  protected readonly results = toSignal(
    this.search.valueChanges.pipe(
      debounceTime(250),
      map((q) => q.trim()),
      distinctUntilChanged(),
      switchMap((term) => {
        if (!term || !this.targetKey()) return of<RecordItem[]>([]).pipe(tap(() => this.term.set('')));
        return this.recordsService.query(this.targetKey(), { q: term, pageSize: 8 }).pipe(
          map((res) => res.items),
          catchError(() => of<RecordItem[]>([])),
          tap(() => this.term.set(term))
        );
      })
    ),
    { initialValue: [] as RecordItem[] }
  );

  // aprendo un record già compilato si sa solo l'id: il titolo, se non è già passato di qui, si chiede
  ngOnInit(): void {
    for (const id of [this.value() ?? []].flat().filter(Boolean)) {
      if (knownTitle(id) || !this.targetKey()) continue;
      this.recordsService
        .findOne(this.targetKey(), id)
        .pipe(catchError(() => of(null)), takeUntilDestroyed(this.destroyRef))
        .subscribe((r) => r && this.titles.update((t) => ({ ...t, [id]: r.record.title })));
    }
    if (!this.targetKey()) this.search.disable({ emitEvent: false });
  }

  protected pick(rec: { id: string; title: string }): void {
    this.titles.update((t) => ({ ...t, [rec.id]: rec.title }));
    const current = [this.value() ?? []].flat().filter(Boolean);
    this.value.set(this.multiple() ? [...new Set([...current, rec.id])] : rec.id);
    this.clearSearch();
  }

  protected unpick(id: string): void {
    const next = [this.value() ?? []].flat().filter((v) => v && v !== id);
    this.value.set(this.multiple() ? next : null);
  }

  protected create(): void {
    const text = this.term();
    this.clearSearch();
    this.quick.open({ form: this.targetKey(), text, done: (record) => this.pick(record) });
  }

  // chiude solo l'elenco, non la finestra che contiene il campo
  protected onEscape(event: Event): void {
    if (!this.term()) return;
    event.preventDefault();
    this.clearSearch();
  }

  private clearSearch(): void {
    this.search.setValue('');
    this.term.set('');
  }
}
