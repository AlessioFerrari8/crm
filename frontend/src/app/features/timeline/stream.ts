import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { catchError, map, of, Subject, switchMap, tap } from 'rxjs';

import { UiMenu } from '../../components/ui/menu';
import { RecordContext } from '../../core/record-context';
import { CUSTOMER_KEYS } from '../../models/customer';
import { I18nService } from '../../services/i18n';
import { ActivitiesService } from './activities.service';
import { TimelineEntry } from './entry';
import { TimelineItem } from './timeline.models';
import { TimelineService } from './timeline.service';
import { groupByDay, TIMELINE_FILTERS, TimelineFilter } from './timeline-view';

const PAGE = 30;
// il massimo che il server dà in una volta
const MAX = 100;

// Quello che è successo su un record e su quelli che lo riguardano, dal più recente, un gruppo per giorno
@Component({
  selector: 'app-timeline-stream',
  imports: [TimelineEntry, UiMenu],
  templateUrl: './stream.html',
  host: { class: 'block' }
})
export class TimelineStream {
  protected readonly i18n = inject(I18nService);
  private readonly timeline = inject(TimelineService);
  private readonly activities = inject(ActivitiesService);

  readonly ctx = input.required<RecordContext>();

  protected readonly filters = TIMELINE_FILTERS;
  protected readonly filter = signal<TimelineFilter>('all');
  protected readonly filterMenu = computed(() =>
    this.filters.map((f) => ({ label: this.i18n.t(f.labelKey), checked: f.id === this.filter(), run: () => this.filter.set(f.id) }))
  );
  protected readonly filterName = computed(() => this.i18n.t(this.filters.find((f) => f.id === this.filter())!.labelKey));

  protected readonly items = signal<TimelineItem[] | null>(null);
  protected readonly next = signal<string | null>(null);
  protected readonly loading = signal(true);
  protected readonly failed = signal(false);
  protected readonly customer = computed(() => CUSTOMER_KEYS.includes(this.ctx().objectKey()));
  // un aggiornamento senza campi da mostrare, come uno tornato com'era, non va a schermo. In items resta: conta le pagine già viste
  protected readonly days = computed(() =>
    groupByDay((this.items() ?? []).filter(({ data }) => data.action !== 'update' || data.changes?.length), new Date())
  );

  // il cursore da cui andare avanti, o null per rileggere dall'inizio
  protected readonly load$ = new Subject<string | null>();

  constructor() {
    this.load$
      .pipe(
        tap(() => this.loading.set(true)),
        switchMap((cursor) => {
          const kinds = this.filters.find((f) => f.id === this.filter())!.kinds;
          // rileggendo restano aperte le pagine già viste
          const limit = cursor ? PAGE : Math.min(MAX, Math.max(PAGE, this.items()?.length ?? 0));
          return this.timeline.page(this.ctx().recordId(), kinds, limit, cursor).pipe(
            map((page) => ({ cursor, page })),
            catchError(() => of(null))
          );
        }),
        takeUntilDestroyed()
      )
      .subscribe((answer) => {
        this.loading.set(false);
        this.failed.set(!answer);
        if (!answer) return;
        this.items.update((have) => (answer.cursor ? [...(have ?? []), ...answer.page.items] : answer.page.items));
        this.next.set(answer.page.nextCursor);
      });
    // si rilegge quando cambia il filtro, il record, o qualcuno ha scritto qualcosa
    effect(() => {
      this.filter();
      this.activities.changed();
      this.ctx().record()?.updatedAt;
      untracked(() => this.load$.next(null));
    });
  }
}
