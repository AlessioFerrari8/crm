import { Component, computed, DestroyRef, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { catchError, debounceTime, distinctUntilChanged, map, of, Subject, switchMap } from 'rxjs';

import { labelOf, pluralOf } from '../../../core/label';
import { RecordContext } from '../../../core/record-context';
import { ObjectType } from '../../../models/object-type';
import { RecordItem, RecordLink } from '../../../models/record';
import { ConfirmService } from '../../../services/confirm.service';
import { I18nService } from '../../../services/i18n';
import { ObjectTypeService } from '../../../services/object-type.service';
import { RecordsService } from '../../../services/records.service';

// collegamenti messi a mano con altri record: elenco, aggiunta, rimozione. Quelli dei campi si leggono fra i campi e nei
// riquadri di features/timeline/related.ts; di un campo nascosto, come la richiesta da cui nasce un'attività, solo qui
@Component({
  selector: 'app-links-block',
  imports: [RouterLink],
  templateUrl: './links-block.html',
  host: { class: 'block' }
})
export class LinksBlock {
  protected readonly i18n = inject(I18nService);
  protected readonly labelOf = labelOf;
  protected readonly pluralOf = pluralOf;
  private readonly recordsService = inject(RecordsService);
  private readonly confirmService = inject(ConfirmService);
  private readonly destroyRef = inject(DestroyRef);

  readonly ctx = input.required<RecordContext>();
  protected readonly outgoing = computed(() => this.ctx().outgoing().filter((l) => !this.elsewhere(l)));
  protected readonly incoming = computed(() => this.ctx().incoming().filter((l) => !this.elsewhere(l)));

  protected readonly linkFormOpen = signal(false);
  protected readonly linkTargetKey = signal('');
  protected readonly linkRelationKey = signal('related');

  // tutti i tipi, per la select del target (inclusi i disabilitati: un collegamento resta lecito)
  protected readonly allObjects = toSignal(
    inject(ObjectTypeService).load().pipe(catchError(() => of<ObjectType[]>([]))),
    { initialValue: [] as ObjectType[] }
  );

  // ricerca del record da collegare: per titolo, dentro il tipo scelto, con debounce
  private readonly linkQuery$ = new Subject<string>();
  protected readonly linkResults = toSignal(
    this.linkQuery$.pipe(
      debounceTime(250),
      distinctUntilChanged(),
      switchMap((q) => {
        const key = this.linkTargetKey();
        if (!key || q.trim().length < 1) return of<RecordItem[]>([]);
        return this.recordsService.query(key, { q: q.trim(), pageSize: 8 }).pipe(
          map((r) => r.items),
          catchError(() => of<RecordItem[]>([]))
        );
      })
    ),
    { initialValue: [] as RecordItem[] }
  );

  // il server li chiama <tipo>.<campo>
  protected fromField(link: RecordLink): boolean {
    return link.relationKey.startsWith(`${link.source.objectType?.key ?? this.ctx().objectKey()}.`);
  }

  private elsewhere(link: RecordLink): boolean {
    const [type, field] = link.relationKey.split('.');
    return this.fromField(link) && !this.allObjects().find((t) => t.key === type)?.fields.some((f) => f.key === field && f.hidden);
  }

  protected onLinkSearch(q: string): void {
    this.linkQuery$.next(q);
  }

  protected onTargetType(key: string): void {
    this.linkTargetKey.set(key);
    this.linkQuery$.next(''); // svuota i risultati del tipo precedente
  }

  protected addLink(target: RecordItem): void {
    this.recordsService
      .addLink(this.ctx().recordId(), target.id, this.linkRelationKey().trim() || 'related')
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe(() => {
        this.linkFormOpen.set(false);
        this.ctx().reload();
      });
  }

  protected removeLink(linkId: string): void {
    this.confirmService.ask(this.i18n.t('detail.confirm.removeLink')).then((ok) => {
      if (!ok) return;
      this.recordsService
        .removeLink(this.ctx().recordId(), linkId)
        .pipe(takeUntilDestroyed(this.destroyRef))
        .subscribe(() => this.ctx().reload());
    });
  }

  // rotta verso l'altro record del collegamento (se il backend ha annidato objectType)
  protected routeFor(rec: RecordItem): string[] | null {
    return rec.objectType?.key ? ['/o', rec.objectType.key, rec.id] : null;
  }
}
