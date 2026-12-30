import { Component, computed, inject, input } from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { catchError, of, switchMap } from 'rxjs';

import { UiButton } from '../../components/ui/button';
import { RecordContext } from '../../core/record-context';
import { CUSTOMER_KEYS } from '../../models/customer';
import { I18nService } from '../../services/i18n';
import { ObjectTypeService } from '../../services/object-type.service';
import { ActivitiesService } from './activities.service';
import { aboutOf, relationsOf } from './composer-dto';
import { ComposerState } from './composer-state';
import { TimelineService } from './timeline.service';
import { lastContactWords, nextStepWhen } from './timeline-view';

const NEXT_STEP: Record<string, string> = { task: 'task', event: 'calendar_event', reminder: 'reminder' };

// Sotto il titolo: quando ci si è sentiti l'ultima volta e che cosa viene dopo
@Component({
  selector: 'app-record-summary',
  imports: [RouterLink, UiButton],
  templateUrl: './summary.html'
})
export class RecordSummary {
  protected readonly i18n = inject(I18nService);
  protected readonly composer = inject(ComposerState);
  private readonly timeline = inject(TimelineService);
  private readonly activities = inject(ActivitiesService);
  private readonly types = inject(ObjectTypeService).objects;

  readonly ctx = input.required<RecordContext>();

  // si rilegge quando cambia il record o si scrive qualcosa. null finché non arriva, o se non si può leggere
  private readonly asked = computed(() => ({ id: this.ctx().recordId(), at: this.ctx().record()?.updatedAt, writes: this.activities.changed() }));
  protected readonly summary = toSignal(
    toObservable(this.asked).pipe(switchMap(({ id }) => this.timeline.summary(id).pipe(catchError(() => of(null))))),
    { initialValue: null }
  );

  // su un cliente anche "nessuno" è una notizia, su un prodotto no
  protected readonly customer = computed(() => CUSTOMER_KEYS.includes(this.ctx().objectKey()));
  protected readonly last = computed(() => {
    const last = this.summary()?.lastContact;
    return last ? lastContactWords(last, this.types(), new Date()) : null;
  });
  protected readonly next = computed(() => {
    const next = this.summary()?.nextStep;
    return next ? { title: next.title || this.i18n.t('common.untitled'), link: ['/o', NEXT_STEP[next.kind], next.id], when: nextStepWhen(next, new Date()) } : null;
  });
  // solo dove un'attività può dire di che record parla: altrove non tornerebbe qui
  protected readonly plannable = computed(() => {
    const task = this.types()?.find((t) => t.key === 'task');
    return this.composer.offers('task') && Object.values(relationsOf(task, aboutOf(this.ctx()))).includes(this.ctx().recordId());
  });
}
