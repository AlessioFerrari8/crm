import { Component, computed, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { catchError, firstValueFrom, map, of, switchMap } from 'rxjs';

import { UiSpinner } from '../../components/ui/spinner';
import { I18nService, TranslationKey } from '../../services/i18n';
import { ObjectTypeService } from '../../services/object-type.service';
import { RecordsService } from '../../services/records.service';
import { completionChange, Completions } from './completions';
import { TodayRows } from './today-rows';
import { TodayBlock } from './today.models';
import { TodayService } from './today.service';

// l'elenco intero di un blocco o di una riga dei soldi
@Component({
  selector: 'app-today-list',
  imports: [RouterLink, UiSpinner, TodayRows],
  templateUrl: './today-list.html'
})
export class TodayList {
  private readonly route = inject(ActivatedRoute);
  protected readonly key = toSignal(this.route.paramMap.pipe(map((p) => p.get('key') ?? '')), { initialValue: '' });

  protected readonly i18n = inject(I18nService);
  private readonly api = inject(TodayService);
  private readonly records = inject(RecordsService);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly block = signal<TodayBlock | null>(null);
  protected readonly failed = signal(false);
  protected readonly title = computed(() => this.i18n.t(`today.block.${this.key()}` as TranslationKey));

  protected readonly completions = new Completions(
    (item, closed) => firstValueFrom(this.records.update(item.objectKey, item.id, completionChange(item, closed))),
    (item) => this.block.update((b) => b && { ...b, total: b.total - 1, items: b.items.filter((i) => i.id !== item.id) })
  );

  constructor() {
    inject(ObjectTypeService).load().pipe(takeUntilDestroyed()).subscribe();
    this.destroyRef.onDestroy(() => this.completions.dispose());
    this.route.paramMap
      .pipe(
        switchMap((p) => {
          this.block.set(null);
          this.failed.set(false);
          return this.api.list(p.get('key') ?? '').pipe(catchError(() => {
            this.failed.set(true);
            return of(null);
          }));
        }),
        takeUntilDestroyed()
      )
      .subscribe((block) => this.block.set(block));
  }
}
